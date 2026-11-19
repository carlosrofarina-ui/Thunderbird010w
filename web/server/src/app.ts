import cookie from "@fastify/cookie";
import fastifyStatic from "@fastify/static";
import Fastify, { type FastifyInstance, type FastifyReply, type FastifyRequest } from "fastify";
import { existsSync } from "node:fs";
import { AuthService, safeEqual, type Session } from "./auth.js";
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
const MINUTE_MS = 60_000;

declare module "fastify" {
  interface FastifyRequest {
    session: Session | null;
  }
}

export interface AppDeps {
  config: Config;
  db: Db;
  auth?: AuthService;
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

const UNSAFE_METHODS = new Set(["POST", "PUT", "PATCH", "DELETE"]);

export async function buildApp(deps: AppDeps): Promise<FastifyInstance> {
  const { config, db } = deps;
  const auth = deps.auth ?? new AuthService(db, config.sessionTtlHours);
  const limiter = deps.rateLimiter ?? new LoginRateLimiter();
  const sleep = deps.sleep ?? ((ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms)));

  const app = Fastify({
    logger: deps.logger ?? false,
    // Só confia em X-Forwarded-For vindo dos proxies listados em MANDAI_TRUSTED_PROXY (ex.: o Caddy).
    trustProxy: config.trustedProxies.length > 0 ? config.trustedProxies : false,
    bodyLimit: 64 * 1024,
  });

  await app.register(cookie);

  app.decorateRequest("session", null);

  app.addHook("onSend", async (_req, reply) => {
    reply.header("X-Content-Type-Options", "nosniff");
    reply.header("Referrer-Policy", "no-referrer");
    // Rotas com política própria (o corpo do e-mail, emoldurado pelo painel) definem a sua; o resto usa esta.
    if (!reply.hasHeader("X-Frame-Options")) reply.header("X-Frame-Options", "DENY");
    if (!reply.hasHeader("Content-Security-Policy")) {
      reply.header(
        "Content-Security-Policy",
        "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'; " +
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

  const box = new SecretBox(config.secret);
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
      return reply.code(401).send({ error: "credenciais_invalidas" });
    }

    const oldToken = req.cookies[SESSION_COOKIE];
    if (oldToken) auth.deleteSession(oldToken);

    const { token, session } = auth.createSession(user);
    reply.setCookie(SESSION_COOKIE, token, {
      httpOnly: true,
      secure: config.cookieSecure,
      sameSite: "strict",
      path: "/",
      expires: new Date(session.expiresAt),
    });
    return { user: { username: user.username, isAdmin: user.isAdmin }, csrfToken: session.csrfToken };
  });

  app.post("/api/logout", async (req, reply) => {
    const token = req.cookies[SESSION_COOKIE];
    if (token) auth.deleteSession(token);
    reply.clearCookie(SESSION_COOKIE, { path: "/", httpOnly: true, secure: config.cookieSecure, sameSite: "strict" });
    return { ok: true };
  });

  if (existsSync(config.clientDir)) {
    await app.register(fastifyStatic, { root: config.clientDir, wildcard: false });
    app.setNotFoundHandler((req, reply) => {
      if (req.method === "GET" && !req.url.startsWith("/api/")) {
        return reply.type("text/html").sendFile("index.html");
      }
      return reply.code(404).send({ error: "nao_encontrado" });
    });
  }

  const purgeTimer = setInterval(() => auth.purgeExpiredSessions(), 60 * MINUTE_MS);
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
