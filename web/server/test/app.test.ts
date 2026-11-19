import type { FastifyInstance } from "fastify";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { buildApp, CSRF_HEADER, SESSION_COOKIE } from "../src/app.js";
import { AuthService, LoginRateLimiter } from "../src/auth.js";
import { ConfigError, loadConfig, type Config } from "../src/config.js";
import { openDatabase, type Db } from "../src/db.js";

const PASSWORD = "senha-forte-123";

function testConfig(): Config {
  return loadConfig({
    MANDAI_SECRET: "s".repeat(40),
    MANDAI_CLIENT_DIR: "/nao/existe",
  });
}

describe("API de login", () => {
  let db: Db;
  let app: FastifyInstance;
  let clock: number;

  beforeEach(async () => {
    clock = 1_000_000;
    db = openDatabase(":memory:");
    const config = testConfig();
    const auth = new AuthService(db, config.sessionTtlHours, () => clock);
    await auth.ensureInitialAdmin("admin", PASSWORD);
    const rateLimiter = new LoginRateLimiter({ maxFailures: 3, windowMs: 60_000, lockMs: 60_000 }, () => clock);
    app = await buildApp({ config, db, auth, rateLimiter });
  });

  afterEach(async () => {
    await app.close();
    db.close();
  });

  const login = (username: string, password: string, ip = "10.0.0.1") =>
    app.inject({ method: "POST", url: "/api/login", payload: { username, password }, remoteAddress: ip });

  function sessionCookie(res: { cookies: { name: string; value: string }[] }): string {
    const cookie = res.cookies.find((c) => c.name === SESSION_COOKIE);
    if (!cookie) throw new Error("sem cookie");
    return cookie.value;
  }

  it("health responde ok", async () => {
    const res = await app.inject({ method: "GET", url: "/api/health" });
    expect(res.json()).toEqual({ status: "ok" });
  });

  it("login correto abre sessão com cookie seguro", async () => {
    const res = await login("admin", PASSWORD);
    expect(res.statusCode).toBe(200);
    const cookie = res.cookies.find((c) => c.name === SESSION_COOKIE);
    expect(cookie?.httpOnly).toBe(true);
    expect(cookie?.secure).toBe(true);
    expect(cookie?.sameSite).toBe("Strict");
    expect(res.json().csrfToken).toBeTypeOf("string");

    const session = await app.inject({ method: "GET", url: "/api/session", cookies: { [SESSION_COOKIE]: cookie!.value } });
    expect(session.statusCode).toBe(200);
    expect(session.json().user.username).toBe("admin");
  });

  it("usuário sem diferenciar maiúsculas", async () => {
    expect((await login("ADMIN", PASSWORD)).statusCode).toBe(200);
  });

  it("senha errada e usuário inexistente dão a mesma resposta", async () => {
    const wrong = await login("admin", "errada");
    const missing = await login("ninguem", "errada", "10.0.0.2");
    expect(wrong.statusCode).toBe(401);
    expect(missing.statusCode).toBe(401);
    expect(wrong.json()).toEqual(missing.json());
    expect(wrong.cookies).toHaveLength(0);
  });

  it("sem sessão, /api/session dá 401", async () => {
    expect((await app.inject({ method: "GET", url: "/api/session" })).statusCode).toBe(401);
  });

  it("bloqueia após tentativas erradas e libera depois do tempo", async () => {
    for (let i = 0; i < 3; i++) await login("admin", "errada");
    const blocked = await login("admin", PASSWORD);
    expect(blocked.statusCode).toBe(429);
    expect(blocked.headers["retry-after"]).toBe("60");

    clock += 61_000;
    expect((await login("admin", PASSWORD)).statusCode).toBe(200);
  });

  it("bloqueio por usuário vale mesmo trocando de IP", async () => {
    for (let i = 0; i < 3; i++) await login("admin", "errada", `10.0.1.${i}`);
    expect((await login("admin", PASSWORD, "10.0.2.1")).statusCode).toBe(429);
  });

  it("login exige JSON (bloqueia formulário de outro site)", async () => {
    const res = await app.inject({
      method: "POST",
      url: "/api/login",
      headers: { "content-type": "text/plain" },
      payload: JSON.stringify({ username: "admin", password: PASSWORD }),
    });
    expect(res.statusCode).toBe(415);
  });

  it("rejeita origem de outro site", async () => {
    const res = await app.inject({
      method: "POST",
      url: "/api/login",
      headers: { origin: "https://evil.example" },
      payload: { username: "admin", password: PASSWORD },
    });
    expect(res.statusCode).toBe(403);
  });

  it("com sessão, pedidos que alteram estado exigem o token CSRF", async () => {
    const res = await login("admin", PASSWORD);
    const token = sessionCookie(res);
    const csrf = res.json().csrfToken as string;

    const noCsrf = await app.inject({ method: "POST", url: "/api/logout", cookies: { [SESSION_COOKIE]: token } });
    expect(noCsrf.statusCode).toBe(403);
    expect(noCsrf.json().error).toBe("csrf_invalido");

    const badCsrf = await app.inject({
      method: "POST",
      url: "/api/logout",
      cookies: { [SESSION_COOKIE]: token },
      headers: { [CSRF_HEADER]: "x".repeat(csrf.length) },
    });
    expect(badCsrf.statusCode).toBe(403);

    const ok = await app.inject({
      method: "POST",
      url: "/api/logout",
      cookies: { [SESSION_COOKIE]: token },
      headers: { [CSRF_HEADER]: csrf },
    });
    expect(ok.statusCode).toBe(200);

    const after = await app.inject({ method: "GET", url: "/api/session", cookies: { [SESSION_COOKIE]: token } });
    expect(after.statusCode).toBe(401);
  });

  it("sessão expira", async () => {
    const token = sessionCookie(await login("admin", PASSWORD));
    clock += 13 * 60 * 60 * 1000;
    const res = await app.inject({ method: "GET", url: "/api/session", cookies: { [SESSION_COOKIE]: token } });
    expect(res.statusCode).toBe(401);
  });

  it("envia cabeçalhos de segurança", async () => {
    const res = await app.inject({ method: "GET", url: "/api/health" });
    expect(res.headers["x-frame-options"]).toBe("DENY");
    expect(res.headers["content-security-policy"]).toContain("frame-ancestors 'none'");
  });
});

describe("configuração", () => {
  it("exige MANDAI_SECRET longo", () => {
    expect(() => loadConfig({})).toThrow(ConfigError);
    expect(() => loadConfig({ MANDAI_SECRET: "curto" })).toThrow(ConfigError);
  });

  it("exige senha de admin forte", () => {
    expect(() => loadConfig({ MANDAI_SECRET: "s".repeat(40), MANDAI_ADMIN_PASSWORD: "123" })).toThrow(ConfigError);
  });
});

describe("administrador inicial", () => {
  it("só é criado com o banco vazio", async () => {
    const db = openDatabase(":memory:");
    const auth = new AuthService(db, 12);
    expect(await auth.ensureInitialAdmin()).toBe("missing");
    expect(await auth.ensureInitialAdmin("admin", PASSWORD)).toBe("created");
    expect(await auth.ensureInitialAdmin("outro", PASSWORD)).toBe("exists");
    expect(auth.countUsers()).toBe(1);
    db.close();
  });
});
