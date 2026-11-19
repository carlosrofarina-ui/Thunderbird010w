import cookie from "@fastify/cookie";
import fastifyStatic from "@fastify/static";
import Fastify, { type FastifyInstance, type FastifyReply, type FastifyRequest } from "fastify";
import { existsSync } from "node:fs";
import { AuthService, LoginRateLimiter, safeEqual, type Session } from "./auth.js";
import type { Config } from "./config.js";
import type { Db } from "./db.js";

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
}

const UNSAFE_METHODS = new Set(["POST", "PUT", "PATCH", "DELETE"]);

export async function buildApp(deps: AppDeps): Promise<FastifyInstance> {
  const { config, db } = deps;
  const auth = deps.auth ?? new AuthService(db, config.sessionTtlHours);
  const limiter =
    deps.rateLimiter ?? new LoginRateLimiter({ maxFailures: 5, windowMs: 15 * MINUTE_MS, lockMs: 15 * MINUTE_MS });

  const app = Fastify({
    logger: deps.logger ?? false,
    trustProxy: config.trustProxy,
    bodyLimit: 64 * 1024,
  });

  await app.register(cookie);

  app.decorateRequest("session", null);

  app.addHook("onSend", async (_req, reply) => {
    reply.header("X-Content-Type-Options", "nosniff");
    reply.header("X-Frame-Options", "DENY");
    reply.header("Referrer-Policy", "no-referrer");
    reply.header(
      "Content-Security-Policy",
      "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'; " +
        "base-uri 'none'; form-action 'self'; object-src 'none'",
    );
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
    // Com sessão aberta, exige o token CSRF (padrão "synchronizer token").
    if (req.session) {
      const header = req.headers[CSRF_HEADER];
      if (typeof header !== "string" || !safeEqual(header, req.session.csrfToken)) {
        return reply.code(403).send({ error: "csrf_invalido" });
      }
    }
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

    const keys = [`ip:${req.ip}`, `user:${username.toLowerCase()}`];
    const retryAfter = Math.max(...keys.map((k) => limiter.retryAfterSeconds(k)));
    if (retryAfter > 0) {
      reply.header("Retry-After", String(retryAfter));
      return reply.code(429).send({ error: "muitas_tentativas", retryAfter });
    }

    const user = await auth.verifyCredentials(username, password);
    if (!user) {
      keys.forEach((k) => limiter.recordFailure(k));
      return reply.code(401).send({ error: "credenciais_invalidas" });
    }
    keys.forEach((k) => limiter.reset(k));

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
    return new URL(origin).host === req.host;
  } catch {
    return false;
  }
}
