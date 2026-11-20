import cookie from "@fastify/cookie";
import fastifyStatic from "@fastify/static";
import Fastify, { LogController, type FastifyError, type FastifyInstance, type FastifyReply, type FastifyRequest } from "fastify";
import { existsSync } from "node:fs";
import { AuthService, MAX_PASSWORD_LENGTH, passwordProblem, safeEqual, type Session } from "./auth.js";
import { AuditLog, type AuditEvent } from "./audit.js";
import type { Config } from "./config.js";
import { SecretBox } from "./crypto.js";
import { AiStore } from "./ai/store.js";
import { registerAiRoutes, type AiRouteOptions } from "./ai/routes.js";
import { AccountStore } from "./mail/accounts.js";
import { DEFAULT_TIMEOUTS, type MailOptions } from "./mail/client.js";
import { defaultResolver } from "./mail/hosts.js";
import type { MailLimitConfig } from "./mail/limits.js";
import { registerMailRoutes } from "./mail/routes.js";
import type { UploadStore } from "./mail/uploads.js";
import type { Db } from "./db.js";
import { LoginRateLimiter } from "./rateLimit.js";

export const SESSION_COOKIE = "mandai_session";
export const CSRF_HEADER = "x-csrf-token";

const MAX_USERNAME = 128;
const MAX_PASSWORD = 1024;
const USERNAME_RE = /^[A-Za-z0-9._@-]{3,64}$/;
const MINUTE_MS = 60_000;

declare module "fastify" {
  interface FastifyRequest {
    session: Session | null;
  }
  interface FastifyInstance {
    /** Todas as rotas registradas (método + caminho): os testes conferem que nenhuma escapa do CSRF/sessão. */
    registeredRoutes: { method: string; url: string }[];
  }
}

export interface AppDeps {
  config: Config;
  db: Db;
  auth?: AuthService;
  audit?: AuditLog;
  rateLimiter?: LoginRateLimiter;
  logger?: boolean;
  /** Espera usada no atraso progressivo por usuário (substituível nos testes). */
  sleep?: (ms: number) => Promise<void>;
  /** Opções de IMAP/SMTP (substituíveis nos testes, ex.: resolvedor DNS falso). */
  mail?: Partial<MailOptions>;
  /** Limites das rotas de e-mail (substituíveis nos testes). */
  mailLimits?: Partial<MailLimitConfig>;
  /** Relógio das janelas de limite (substituível nos testes). */
  now?: () => number;
  /** Envios de e-mail por hora por usuário (substituível nos testes). */
  sendsPerHour?: number;
  /** Destinatários por hora por usuário (substituível nos testes). */
  recipientsPerHour?: number;
  /** Anexos enviados antes do envio (testes injetam um próprio). */
  uploads?: UploadStore;
  /**
   * IA: só os testes mexem aqui (fetch/endereço falsos da OpenRouter, limites menores). Em produção a OpenRouter
   * é sempre https://openrouter.ai/api/v1/chat/completions, sem configuração por ambiente ou por usuário.
   */
  ai?: Partial<Pick<AiRouteOptions, "client" | "source" | "callsPerWindow" | "mailFailuresPerWindow" | "windowMs" | "concurrency">>;
}

const PERMISSIONS_POLICY =
  "accelerometer=(), camera=(), geolocation=(), gyroscope=(), magnetometer=(), microphone=(), payment=(), usb=(), " +
  "interest-cohort=()";

const UNSAFE_METHODS = new Set(["POST", "PUT", "PATCH", "DELETE"]);

export async function buildApp(deps: AppDeps): Promise<FastifyInstance> {
  const { config, db } = deps;
  const auth = deps.auth ?? new AuthService(db, config.sessionTtlHours, deps.now, config.sessionIdleMinutes);
  // O estado do limite de login fica no SQLite: reiniciar o servidor não zera bloqueios.
  const limiter = deps.rateLimiter ?? new LoginRateLimiter(undefined, deps.now, db);
  const sleep = deps.sleep ?? ((ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms)));

  const app = Fastify({
    // Log mínimo: sem log de cada pedido (URLs levam ids e buscas) e sem cabeçalhos; só eventos de segurança e erros.
    logger: deps.logger ? { level: "info", redact: ["req.headers.cookie", "req.headers.authorization"] } : false,
    logController: new LogController({ disableRequestLogging: true }),
    // Corpos inválidos viram 400 (em vez de o ajv "limpar" campos extras em silêncio).
    ajv: { customOptions: { removeAdditional: false } },
    // Só confia em X-Forwarded-For vindo dos proxies listados em MANDAI_TRUSTED_PROXY (ex.: o Caddy).
    trustProxy: config.trustedProxies.length > 0 ? config.trustedProxies : false,
    bodyLimit: 64 * 1024,
  });

  const registeredRoutes: { method: string; url: string }[] = [];
  app.decorate("registeredRoutes", registeredRoutes);
  app.addHook("onRoute", (route) => {
    for (const method of [route.method].flat()) registeredRoutes.push({ method, url: route.url });
  });

  await app.register(cookie);

  app.decorateRequest("session", null);

  const audit =
    deps.audit ??
    new AuditLog(db, deps.now, (event, f) => app.log.info({ security: event, userId: f.userId, ip: f.ip }, "evento de segurança"));
  const record = (event: AuditEvent, req: FastifyRequest, extra: { userId?: number | null; username?: string | null; detail?: string } = {}) =>
    audit.record(event, {
      userId: extra.userId ?? req.session?.user.id ?? null,
      username: extra.username ?? req.session?.user.username ?? null,
      ip: req.ip,
      detail: extra.detail,
    });
  audit.purgeOld();

  // Erros: nunca devolvem a mensagem interna (caminhos, SQL, texto de bibliotecas). Só um código estável.
  app.setErrorHandler((error: FastifyError, req, reply) => {
    const err = error;
    const status = typeof err.statusCode === "number" && err.statusCode >= 400 ? err.statusCode : 500;
    if (status >= 500) {
      req.log.error({ name: err.name, code: err.code }, "erro interno");
      return reply.code(500).send({ error: "erro_interno" });
    }
    const codes: Record<number, string> = { 413: "corpo_grande", 415: "tipo_invalido", 429: "muitas_tentativas" };
    return reply.code(status).send({ error: err.validation ? "dados_invalidos" : (codes[status] ?? "requisicao_invalida") });
  });

  app.addHook("onSend", async (req, reply) => {
    reply.header("X-Content-Type-Options", "nosniff");
    reply.header("Referrer-Policy", "no-referrer");
    reply.header("Permissions-Policy", PERMISSIONS_POLICY);
    reply.header("Cross-Origin-Opener-Policy", "same-origin");
    // A rota do corpo do e-mail (emoldurada, X-Frame-Options próprio) fica de fora do CORP: só o painel a carrega.
    if (!reply.hasHeader("X-Frame-Options")) reply.header("Cross-Origin-Resource-Policy", "same-origin");
    // Respostas da API (dados de e-mail, sessão) nunca ficam em cache do navegador ou de proxies.
    if (req.url.startsWith("/api/") && !reply.hasHeader("Cache-Control")) reply.header("Cache-Control", "no-store");
    // Rotas com política própria (o corpo do e-mail, emoldurado pelo painel) definem a sua; o resto usa esta.
    if (!reply.hasHeader("X-Frame-Options")) reply.header("X-Frame-Options", "DENY");
    if (!reply.hasHeader("Content-Security-Policy")) {
      reply.header(
        "Content-Security-Policy",
        "default-src 'self'; img-src 'self' data:; style-src 'self'; frame-ancestors 'none'; " +
          "base-uri 'none'; form-action 'self'; object-src 'none'",
      );
    }
  });

  app.addHook("onRequest", async (req: FastifyRequest, reply: FastifyReply) => {
    if (!req.url.startsWith("/api/")) return;
    req.session = auth.getSession(req.cookies[SESSION_COOKIE]);

    if (!UNSAFE_METHODS.has(req.method)) return;

    // Pedidos que alteram estado: a origem, quando informada, precisa ser o próprio site.
    const origin = req.headers.origin;
    if (origin !== undefined && !isSameOrigin(origin, req)) {
      return reply.code(403).send({ error: "origem_invalida" });
    }
    const fetchSite = req.headers["sec-fetch-site"];
    if (fetchSite !== undefined && fetchSite !== "same-origin" && fetchSite !== "none") {
      return reply.code(403).send({ error: "origem_invalida" });
    }
    // Com sessão aberta, exige o token CSRF (padrão "synchronizer token").
    if (req.session) {
      const header = req.headers[CSRF_HEADER];
      if (typeof header !== "string" || !safeEqual(header, req.session.csrfToken)) {
        return reply.code(403).send({ error: "csrf_invalido" });
      }
    }
  });

  const box = new SecretBox(config.secret, config.secretId);
  const accounts = new AccountStore(db, box);
  const mailOptions: MailOptions = {
    allowPrivateHosts: config.allowPrivateMailHosts,
    resolver: defaultResolver,
    ...DEFAULT_TIMEOUTS,
    ...deps.mail,
  };
  const runtime = registerMailRoutes(app, accounts, {
    mail: mailOptions,
    allowInsecure: config.allowInsecureMail,
    extraPorts: config.extraMailPorts,
    limits: deps.mailLimits,
    now: deps.now,
    sendsPerHour: deps.sendsPerHour,
    recipientsPerHour: deps.recipientsPerHour,
    uploads: deps.uploads,
  });
  registerAiRoutes(app, accounts, new AiStore(db, box, deps.now), {
    ...deps.ai,
    mail: mailOptions,
    runtime,
    now: deps.now,
  });

  app.get("/api/health", async () => ({ status: "ok" }));

  app.get("/api/session", async (req, reply) => {
    if (!req.session) return reply.code(401).send({ error: "nao_autenticado" });
    return {
      user: { username: req.session.user.username, isAdmin: req.session.user.isAdmin },
      csrfToken: req.session.csrfToken,
    };
  });

  const cookieOptions = { path: "/", httpOnly: true, secure: config.cookieSecure, sameSite: "strict" as const };
  const setSessionCookie = (reply: FastifyReply, token: string, expiresAt: number) =>
    reply.setCookie(SESSION_COOKIE, token, { ...cookieOptions, expires: new Date(expiresAt) });
  const clearSessionCookie = (reply: FastifyReply) => reply.clearCookie(SESSION_COOKIE, cookieOptions);
  const sessionMeta = (req: FastifyRequest) => ({ ip: req.ip, userAgent: String(req.headers["user-agent"] ?? "") });

  app.post("/api/login", async (req, reply) => {
    // Só JSON: formulários de outros sites não conseguem enviar application/json sem CORS.
    if (!req.headers["content-type"]?.toLowerCase().startsWith("application/json")) {
      return reply.code(415).send({ error: "tipo_invalido" });
    }
    const body = req.body as { username?: unknown; password?: unknown } | null;
    const username = typeof body?.username === "string" ? body.username.trim() : "";
    const password = typeof body?.password === "string" ? body.password : "";
    if (!username || !password || username.length > MAX_USERNAME || password.length > MAX_PASSWORD) {
      return reply.code(400).send({ error: "dados_invalidos" });
    }

    const attempt = limiter.begin(req.ip, username.toLowerCase());
    if (!attempt.allowed) {
      reply.header("Retry-After", String(attempt.retryAfterSeconds));
      return reply.code(429).send({ error: "muitas_tentativas", retryAfter: attempt.retryAfterSeconds });
    }
    let user;
    try {
      if (attempt.delayMs > 0) await sleep(attempt.delayMs);
      user = await auth.verifyCredentials(username, password);
      if (user) attempt.succeed();
    } finally {
      attempt.end();
    }
    if (!user) {
      // Só grava o nome se o usuário existe (quem digita a senha no campo errado não deixa a senha na trilha).
      const known = auth.findUser(username);
      record("login_fail", req, { userId: known?.id ?? null, username: known?.username ?? null });
      if (attempt.locked) record("lockout", req, { userId: known?.id ?? null, username: known?.username ?? null });
      return reply.code(401).send({ error: "credenciais_invalidas" });
    }

    // Login é evento de privilégio: a sessão anterior (se houver) morre e a nova tem token e CSRF novos.
    const { token, session } = auth.rotateSession(req.cookies[SESSION_COOKIE], user, sessionMeta(req));
    record("login_ok", req, { userId: user.id, username: user.username });
    setSessionCookie(reply, token, session.expiresAt);
    return { user: { username: user.username, isAdmin: user.isAdmin }, csrfToken: session.csrfToken };
  });

  // Sair exige sessão (e, por isso, o token CSRF): sem sessão só limpa o cookie e avisa com 401.
  app.post("/api/logout", async (req, reply) => {
    clearSessionCookie(reply);
    if (!req.session) return reply.code(401).send({ error: "nao_autenticado" });
    auth.deleteSession(req.cookies[SESSION_COOKIE]!);
    record("logout", req);
    return { ok: true };
  });

  // ---- Rotas que exigem sessão (o CSRF dos métodos que alteram estado já é checado no onRequest global) ----
  app.register(async (scope) => {
    // onRequest (antes da validação do corpo): sem sessão, nada além de 401, nem mensagens de validação.
    scope.addHook("onRequest", async (req, reply) => {
      if (!req.session) return reply.code(401).send({ error: "nao_autenticado" });
    });
    const adminOnly = async (req: FastifyRequest, reply: FastifyReply) => {
      if (!req.session!.user.isAdmin) return reply.code(403).send({ error: "somente_admin" });
    };
    const me = (req: FastifyRequest) => req.session!.user;

    // Sessões abertas do próprio usuário (a atual vem marcada).
    scope.get("/api/sessions", async (req) => ({
      sessions: auth.listSessions(me(req).id).map((s) => ({ ...s, current: s.id === req.session!.id })),
    }));

    scope.delete("/api/sessions/:id", async (req, reply) => {
      const { id } = req.params as { id: string };
      if (!auth.revokeSession(me(req).id, id)) return reply.code(404).send({ error: "nao_encontrado" });
      record("session_revoked", req, { detail: `sessão ${id.slice(0, 8)}` });
      if (id === req.session!.id) clearSessionCookie(reply);
      return { ok: true };
    });

    // "Sair de todas as sessões": inclui a atual.
    scope.post("/api/sessions/revoke-all", async (req, reply) => {
      const count = auth.revokeAllSessions(me(req).id);
      record("logout_all", req, { detail: `${count} sessões` });
      clearSessionCookie(reply);
      return { ok: true, revoked: count };
    });

    const passwordSchema = {
      body: {
        type: "object",
        required: ["currentPassword", "newPassword"],
        additionalProperties: false,
        properties: {
          currentPassword: { type: "string", minLength: 1, maxLength: MAX_PASSWORD_LENGTH },
          newPassword: { type: "string", minLength: 1, maxLength: MAX_PASSWORD_LENGTH },
        },
      },
    };
    // Trocar a senha: exige a senha atual (com o mesmo limite de tentativas do login), encerra todas as outras
    // sessões e troca o token da atual.
    scope.post("/api/password", { schema: passwordSchema }, async (req, reply) => {
      const { currentPassword, newPassword } = req.body as { currentPassword: string; newPassword: string };
      const user = me(req);
      const problem = passwordProblem(newPassword, user.username);
      if (problem) return reply.code(400).send({ error: "senha_fraca", message: problem });
      if (safeEqual(currentPassword, newPassword)) {
        return reply.code(400).send({ error: "senha_fraca", message: "A nova senha precisa ser diferente da atual." });
      }
      // Chave própria (pw:<usuário>): errar a senha atual aqui não gera atraso no login do mesmo usuário.
      const attempt = limiter.begin(req.ip, `pw:${user.username.toLowerCase()}`);
      if (!attempt.allowed) {
        reply.header("Retry-After", String(attempt.retryAfterSeconds));
        return reply.code(429).send({ error: "muitas_tentativas", retryAfter: attempt.retryAfterSeconds });
      }
      let changed = false;
      try {
        if (attempt.delayMs > 0) await sleep(attempt.delayMs);
        changed = await auth.changePassword(user.id, currentPassword, newPassword);
        if (changed) attempt.succeed();
      } finally {
        attempt.end();
      }
      if (!changed) {
        if (attempt.locked) record("lockout", req);
        return reply.code(403).send({ error: "senha_atual_incorreta", message: "A senha atual não confere." });
      }
      auth.revokeAllSessions(user.id);
      const rotated = auth.rotateSession(undefined, user, sessionMeta(req));
      record("password_change", req);
      setSessionCookie(reply, rotated.token, rotated.session.expiresAt);
      return { ok: true, csrfToken: rotated.session.csrfToken };
    });

    // ---- Administração (só admin): usuários e trilha de auditoria ----
    scope.get("/api/users", { onRequest: adminOnly }, async () => ({ users: auth.listUsers() }));

    scope.post(
      "/api/users",
      {
        onRequest: adminOnly,
        schema: {
          body: {
            type: "object",
            required: ["username", "password"],
            additionalProperties: false,
            properties: {
              username: { type: "string", minLength: 1, maxLength: MAX_USERNAME },
              password: { type: "string", minLength: 1, maxLength: MAX_PASSWORD_LENGTH },
              isAdmin: { type: "boolean" },
            },
          },
        },
      },
      async (req, reply) => {
        const body = req.body as { username: string; password: string; isAdmin?: boolean };
        const username = body.username.trim();
        if (!USERNAME_RE.test(username)) {
          return reply.code(400).send({
            error: "dados_invalidos",
            field: "username",
            message: "Usuário: 3 a 64 caracteres (letras, números, ponto, hífen, sublinhado ou @).",
          });
        }
        const problem = passwordProblem(body.password, username);
        if (problem) return reply.code(400).send({ error: "senha_fraca", field: "password", message: problem });
        try {
          const created = await auth.createUser(username, body.password, body.isAdmin === true);
          record("user_add", req, { detail: `usuário ${created.id}${created.isAdmin ? " (admin)" : ""}` });
          return reply.code(201).send({ user: created });
        } catch (err) {
          if (err instanceof Error && /UNIQUE/i.test(err.message)) {
            return reply.code(409).send({ error: "usuario_existe", message: "Já existe um usuário com esse nome." });
          }
          throw err;
        }
      },
    );

    scope.delete("/api/users/:id", { onRequest: adminOnly }, async (req, reply) => {
      const id = Number((req.params as { id: string }).id);
      if (!Number.isInteger(id) || id < 1) return reply.code(404).send({ error: "nao_encontrado" });
      if (id === me(req).id) {
        return reply.code(400).send({ error: "proprio_usuario", message: "Você não pode remover a si mesmo." });
      }
      if (!auth.deleteUser(id)) return reply.code(404).send({ error: "nao_encontrado" });
      record("user_remove", req, { detail: `usuário ${id}` });
      return { ok: true };
    });

    scope.get("/api/audit", { onRequest: adminOnly }, async (req, reply) => {
      const q = req.query as { limit?: string; before?: string };
      const limit = q.limit === undefined ? 100 : Number(q.limit);
      const before = q.before === undefined ? undefined : Number(q.before);
      if (!Number.isInteger(limit) || limit < 1 || (before !== undefined && (!Number.isInteger(before) || before < 1))) {
        return reply.code(400).send({ error: "dados_invalidos" });
      }
      return { entries: audit.list(limit, before) };
    });
  });

  // Auditoria de ações das rotas de e-mail e IA (nada do corpo da requisição é gravado: só o tipo do evento).
  app.addHook("onResponse", async (req, reply) => {
    if (!req.session || reply.statusCode >= 300) return;
    const route = `${req.method} ${req.routeOptions.url}`;
    const params = req.params as { id?: string } | undefined;
    switch (route) {
      case "POST /api/accounts":
        return record("mail_account_add", req);
      case "DELETE /api/accounts/:id":
        return record("mail_account_remove", req, { detail: `conta ${params?.id}` });
      case "PUT /api/ai/settings":
        if ((req.body as { apiKey?: unknown } | null)?.apiKey) record("ai_key_set", req);
        return;
      case "DELETE /api/ai/settings":
        return record("ai_key_removed", req);
      case "POST /api/accounts/:id/send":
        return record("mail_send", req, { detail: `conta ${params?.id}` });
    }
  });

  const hasClient = existsSync(config.clientDir);
  if (hasClient) await app.register(fastifyStatic, { root: config.clientDir, wildcard: false });
  app.setNotFoundHandler((req, reply) => {
    if (hasClient && req.method === "GET" && !req.url.startsWith("/api/")) {
      return reply.type("text/html").sendFile("index.html");
    }
    return reply.code(404).send({ error: "nao_encontrado" });
  });

  const purgeTimer = setInterval(() => {
    auth.purgeExpiredSessions();
    audit.purgeOld();
  }, 60 * MINUTE_MS);
  purgeTimer.unref();
  app.addHook("onClose", async () => clearInterval(purgeTimer));

  return app;
}

function isSameOrigin(origin: string, req: FastifyRequest): boolean {
  try {
    const url = new URL(origin);
    // Normaliza a porta padrão (ex.: "site:443" e "site" são o mesmo host).
    return url.host === new URL(`${url.protocol}//${req.host}`).host;
  } catch {
    return false;
  }
}
