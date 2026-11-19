import type { FastifyInstance } from "fastify";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { buildApp, CSRF_HEADER, SESSION_COOKIE } from "../src/app.js";
import { AuthService } from "../src/auth.js";
import { ConfigError, loadConfig, type Config } from "../src/config.js";
import { openDatabase, type Db } from "../src/db.js";
import { DEFAULT_RATE_LIMIT, ipKey, LoginRateLimiter, type AllowedAttempt } from "../src/rateLimit.js";
import { mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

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
  let sleeps: number[];

  beforeEach(async () => {
    clock = 1_000_000;
    db = openDatabase(":memory:");
    const config = testConfig();
    const auth = new AuthService(db, config.sessionTtlHours, () => clock);
    await auth.ensureInitialAdmin("admin", PASSWORD);
    sleeps = [];
    const rateLimiter = new LoginRateLimiter(
      { ...DEFAULT_RATE_LIMIT, maxFailures: 3, windowMs: 60_000, lockMs: 60_000, userDelayAfter: 3 },
      () => clock,
    );
    app = await buildApp({ config, db, auth, rateLimiter, sleep: async (ms) => void sleeps.push(ms) });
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

  it("erros de vários IPs não trancam o usuário: só atrasam", async () => {
    for (let i = 0; i < 5; i++) await login("admin", "errada", `10.0.1.${i}`);
    expect(sleeps).toEqual([1000, 2000]);
    const ok = await login("admin", PASSWORD, "10.0.2.1");
    expect(ok.statusCode).toBe(200);
    expect(sleeps.at(-1)).toBe(4000);
    // Login certo zera o atraso do usuário.
    sleeps.length = 0;
    await login("admin", "errada", "10.0.3.1");
    expect(sleeps).toEqual([]);
  });

  it("logins em paralelo não furam o limite", async () => {
    const results = await Promise.all(Array.from({ length: 10 }, () => login("admin", "errada")));
    const codes = results.map((r) => r.statusCode);
    expect(codes.filter((c) => c === 401)).toHaveLength(3);
    expect(codes.filter((c) => c === 429)).toHaveLength(7);
  });

  it("bloqueio por IP vale para qualquer usuário daquele IP", async () => {
    for (let i = 0; i < 3; i++) await login(`u${i}`, "errada", "10.9.9.9");
    expect((await login("admin", PASSWORD, "10.9.9.9")).statusCode).toBe(429);
    expect((await login("admin", PASSWORD, "10.9.9.8")).statusCode).toBe(200);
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

  it("rejeita pedido entre sites (Sec-Fetch-Site)", async () => {
    const res = await app.inject({
      method: "POST",
      url: "/api/login",
      headers: { "sec-fetch-site": "cross-site" },
      payload: { username: "admin", password: PASSWORD },
    });
    expect(res.statusCode).toBe(403);
    const same = await app.inject({
      method: "POST",
      url: "/api/login",
      headers: { "sec-fetch-site": "same-origin", origin: "http://localhost:80" },
      payload: { username: "admin", password: PASSWORD },
    });
    expect(same.statusCode).toBe(200);
  });

  it("com sessão e CSRF certo, ainda rejeita origem de outro site", async () => {
    const res = await login("admin", PASSWORD);
    const out = await app.inject({
      method: "POST",
      url: "/api/logout",
      cookies: { [SESSION_COOKIE]: sessionCookie(res) },
      headers: { [CSRF_HEADER]: res.json().csrfToken, origin: "https://evil.example" },
    });
    expect(out.statusCode).toBe(403);
    expect(out.json().error).toBe("origem_invalida");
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

  it("valida PORT e duração da sessão", () => {
    const base = { MANDAI_SECRET: "s".repeat(40) };
    expect(() => loadConfig({ ...base, PORT: "abc" })).toThrow(ConfigError);
    expect(() => loadConfig({ ...base, PORT: "70000" })).toThrow(ConfigError);
    expect(() => loadConfig({ ...base, MANDAI_SESSION_TTL_HOURS: "0" })).toThrow(ConfigError);
    expect(() => loadConfig({ ...base, MANDAI_SESSION_TTL_HOURS: "NaN" })).toThrow(ConfigError);
    expect(loadConfig({ ...base, PORT: "3000", MANDAI_SESSION_TTL_HOURS: "24" })).toMatchObject({
      port: 3000,
      sessionTtlHours: 24,
    });
  });

  it("remove espaços do usuário admin", () => {
    expect(loadConfig({ MANDAI_SECRET: "s".repeat(40), MANDAI_ADMIN_USER: "  admin " }).adminUser).toBe("admin");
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

describe("arquivos estáticos", () => {
  it("serve a tela e o 404 com cabeçalhos de segurança", async () => {
    const dir = mkdtempSync(join(tmpdir(), "mandai-client-"));
    writeFileSync(join(dir, "index.html"), "<!doctype html><title>t</title>");
    const db = openDatabase(":memory:");
    const config = { ...loadConfig({ MANDAI_SECRET: "s".repeat(40) }), clientDir: dir };
    const app = await buildApp({ config, db });

    for (const url of ["/", "/alguma/rota"]) {
      const res = await app.inject({ method: "GET", url });
      expect(res.statusCode).toBe(200);
      expect(res.body).toContain("<title>t</title>");
      expect(res.headers["content-security-policy"]).toContain("default-src 'self'");
      expect(res.headers["x-frame-options"]).toBe("DENY");
    }
    const notFound = await app.inject({ method: "GET", url: "/api/nada" });
    expect(notFound.statusCode).toBe(404);
    expect(notFound.headers["x-content-type-options"]).toBe("nosniff");
    expect(notFound.headers["content-security-policy"]).toBeDefined();

    await app.close();
    db.close();
  });
});

describe("limitador", () => {
  const opts = { ...DEFAULT_RATE_LIMIT, maxFailures: 3, userDelayAfter: 2, windowMs: 60_000, lockMs: 60_000 };

  function allowed(a: ReturnType<LoginRateLimiter["begin"]>): AllowedAttempt {
    if (!a.allowed) throw new Error("recusado");
    return a;
  }

  it("mantém no máximo maxEntries chaves", () => {
    const limiter = new LoginRateLimiter({ ...DEFAULT_RATE_LIMIT, maxEntries: 30 });
    for (let i = 0; i < 100; i++) allowed(limiter.begin(`10.0.0.${i}`, `u${i}`)).end();
    expect(limiter.size).toBeLessThanOrEqual(30);
  });

  it("poda nunca descarta bloqueios; cheio só de bloqueios recusa", () => {
    const clock = 0;
    const limiter = new LoginRateLimiter({ ...opts, maxEntries: 9 }, () => clock);
    // 3 erros do mesmo IP/usuário bloqueiam ip e ip+usuário (2 chaves bloqueadas + 1 de usuário).
    for (let i = 0; i < 3; i++) allowed(limiter.begin("10.0.0.1", "a")).end();
    for (let i = 0; i < 3; i++) allowed(limiter.begin("10.0.0.2", "b")).end();
    for (let i = 0; i < 20; i++) {
      const a = limiter.begin(`10.1.0.${i}`, `x${i}`);
      if (a.allowed) a.end();
    }
    expect(limiter.begin("10.0.0.1", "a").allowed).toBe(false);
    expect(limiter.begin("10.0.0.2", "b").allowed).toBe(false);

  });

  it("recusa quando o mapa está cheio de bloqueios", () => {
    const limiter = new LoginRateLimiter({ ...opts, maxFailures: 1, maxEntries: 6 }, () => 0);
    allowed(limiter.begin("10.0.0.1", "a")).end(); // bloqueia ip1 e ip1|a
    allowed(limiter.begin("10.0.0.2", "b")).end(); // bloqueia ip2 e ip2|b
    expect(limiter.begin("10.0.0.3", "c").allowed).toBe(false);
    expect(limiter.size).toBe(4);
    expect(limiter.begin("10.0.0.1", "a").allowed).toBe(false);
  });

  it("depois do atraso, só uma tentativa por vez por usuário", () => {
    const limiter = new LoginRateLimiter(opts, () => 0);
    allowed(limiter.begin("10.0.0.1", "admin")).end();
    allowed(limiter.begin("10.0.0.2", "admin")).end();
    const first = allowed(limiter.begin("10.0.0.3", "admin"));
    expect(first.delayMs).toBe(1000);
    const second = limiter.begin("10.0.0.4", "admin");
    expect(second.allowed).toBe(false);
    first.end();
    expect(allowed(limiter.begin("10.0.0.5", "admin")).delayMs).toBe(2000);
  });

  it("teto global de logins simultâneos", () => {
    const limiter = new LoginRateLimiter({ ...DEFAULT_RATE_LIMIT, maxConcurrent: 2 }, () => 0);
    const a = allowed(limiter.begin("10.0.0.1", "a"));
    allowed(limiter.begin("10.0.0.2", "b"));
    expect(limiter.begin("10.0.0.3", "c")).toEqual({ allowed: false, retryAfterSeconds: 1 });
    a.end();
    a.end(); // idempotente
    expect(limiter.begin("10.0.0.3", "c").allowed).toBe(true);
  });

  it("IPv6 é agrupado por /64", () => {
    expect(ipKey("2001:db8:1:2:aaaa::1")).toBe("2001:0db8:0001:0002::/64");
    expect(ipKey("2001:db8:1:2::ffff")).toBe(ipKey("2001:db8:1:2:aaaa::1"));
    expect(ipKey("::1")).toBe("0000:0000:0000:0000::/64");
    expect(ipKey("::ffff:10.0.0.1")).toBe("10.0.0.1");
    expect(ipKey("10.0.0.1")).toBe("10.0.0.1");

    const limiter = new LoginRateLimiter(opts, () => 0);
    for (let i = 1; i <= 3; i++) allowed(limiter.begin(`2001:db8:1:2::${i}`, `u${i}`)).end();
    expect(limiter.begin("2001:db8:1:2:ffff::9", "outro").allowed).toBe(false);
    expect(limiter.begin("2001:db8:1:3::1", "outro").allowed).toBe(true);
  });

  it("janela do usuário desliza a cada erro", () => {
    let clock = 0;
    const limiter = new LoginRateLimiter(opts, () => clock);
    allowed(limiter.begin("10.0.0.1", "admin")).end();
    clock = 50_000;
    allowed(limiter.begin("10.0.0.2", "admin")).end();
    clock = 100_000; // 100 s após o 1º erro, mas só 50 s após o último: contagem continua
    expect(allowed(limiter.begin("10.0.0.3", "admin")).delayMs).toBe(1000);
  });
});

describe("proxy confiável", () => {
  async function ipSeen(trusted: string | undefined, remote: string): Promise<number> {
    const db = openDatabase(":memory:");
    const env: NodeJS.ProcessEnv = { MANDAI_SECRET: "s".repeat(40), MANDAI_CLIENT_DIR: "/nao/existe" };
    if (trusted) env.MANDAI_TRUSTED_PROXY = trusted;
    const auth = new AuthService(db, 12);
    await auth.ensureInitialAdmin("admin", PASSWORD);
    const rateLimiter = new LoginRateLimiter({ ...DEFAULT_RATE_LIMIT, maxFailures: 1 });
    const app = await buildApp({ config: loadConfig(env), db, auth, rateLimiter });
    const send = (xff: string) =>
      app.inject({
        method: "POST",
        url: "/api/login",
        remoteAddress: remote,
        headers: { "x-forwarded-for": xff },
        payload: { username: "admin", password: "errada" },
      });
    await send("1.1.1.1");
    const second = await send("2.2.2.2");
    await app.close();
    db.close();
    return second.statusCode;
  }

  it("sem proxy configurado, ignora X-Forwarded-For", async () => {
    expect(await ipSeen(undefined, "172.30.42.2")).toBe(429);
  });

  it("com o proxy na lista, usa o IP informado por ele", async () => {
    expect(await ipSeen("172.30.42.0/24", "172.30.42.2")).toBe(401);
  });

  it("proxy fora da lista não é confiável", async () => {
    expect(await ipSeen("172.30.42.0/24", "10.9.9.9")).toBe(429);
  });

  it("valida a lista", () => {
    const base = { MANDAI_SECRET: "s".repeat(40) };
    expect(loadConfig({ ...base, MANDAI_TRUSTED_PROXY: "10.0.0.1, 172.30.42.0/24" }).trustedProxies).toEqual([
      "10.0.0.1",
      "172.30.42.0/24",
    ]);
    expect(() => loadConfig({ ...base, MANDAI_TRUSTED_PROXY: "abc" })).toThrow(ConfigError);
    expect(() => loadConfig({ ...base, MANDAI_TRUSTED_PROXY: "10.0.0.0/33" })).toThrow(ConfigError);
  });
});
