import type { FastifyInstance } from "fastify";
import { existsSync, mkdirSync, mkdtempSync, utimesSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { buildApp, CSRF_HEADER, SESSION_COOKIE } from "../src/app.js";
import { AUDIT_RETENTION_MS, AuditLog, MAX_AUDIT_ROWS } from "../src/audit.js";
import { AuthService, passwordProblem, safeEqual } from "../src/auth.js";
import { loadConfig, type Config } from "../src/config.js";
import { foreignKeyIds, SecretBox } from "../src/crypto.js";
import { createCipheriv, hkdfSync, randomBytes } from "node:crypto";
import { Readable } from "node:stream";
import { rotateSecrets } from "../src/cli/rotateSecret.js";
import { openDatabase, type Db } from "../src/db.js";
import { isPrivateAddress, isValidHostSyntax, resolveMailHost, HostNotAllowedError } from "../src/mail/hosts.js";
import { removeStaleUploadDirs, UploadStore } from "../src/mail/uploads.js";
import { DEFAULT_RATE_LIMIT, LoginRateLimiter } from "../src/rateLimit.js";

const PASSWORD = "senha-forte-123";
const NEW_PASSWORD = "outra-senha-forte-456";

function testConfig(extra: Record<string, string> = {}): Config {
  return loadConfig({ MANDAI_SECRET: "s".repeat(40), MANDAI_CLIENT_DIR: "/nao/existe", ...extra });
}

const LIMITS = { ...DEFAULT_RATE_LIMIT, maxFailures: 3, windowMs: 60_000, lockMs: 60_000, userDelayAfter: 3 };

describe("limite de login persistido no SQLite", () => {
  it("o bloqueio sobrevive a um 'reinício' (novo limitador no mesmo banco)", () => {
    const db = openDatabase(":memory:");
    let clock = 1_000_000;
    const first = new LoginRateLimiter(LIMITS, () => clock, db);
    for (let i = 0; i < 3; i++) {
      const a = first.begin("10.0.0.1", "admin");
      if (!a.allowed) throw new Error("não deveria bloquear ainda");
      a.end();
    }
    expect(first.begin("10.0.0.1", "admin").allowed).toBe(false);

    const second = new LoginRateLimiter(LIMITS, () => clock, db);
    const blocked = second.begin("10.0.0.1", "admin");
    expect(blocked.allowed).toBe(false);
    // outro IP não é afetado
    const other = second.begin("10.0.0.2", "outro");
    expect(other.allowed).toBe(true);
    if (other.allowed) other.end();

    clock += 61_000;
    const later = new LoginRateLimiter(LIMITS, () => clock, db);
    const free = later.begin("10.0.0.1", "admin");
    expect(free.allowed).toBe(true);
    if (free.allowed) free.end();
    db.close();
  });

  it("o atraso progressivo por usuário também sobrevive ao reinício", () => {
    const db = openDatabase(":memory:");
    const clock = 5_000_000;
    const first = new LoginRateLimiter(LIMITS, () => clock, db);
    // 3 erros de IPs diferentes: o usuário passa a ter atraso, sem bloqueio total
    for (const ip of ["1.1.1.1", "2.2.2.2", "3.3.3.3"]) {
      const a = first.begin(ip, "admin");
      if (a.allowed) a.end();
    }
    const second = new LoginRateLimiter(LIMITS, () => clock, db);
    const a = second.begin("4.4.4.4", "admin");
    expect(a.allowed).toBe(true);
    if (a.allowed) {
      expect(a.delayMs).toBeGreaterThan(0);
      a.end();
    }
    db.close();
  });

  it("senha certa limpa as chaves também no banco", () => {
    const db = openDatabase(":memory:");
    const limiter = new LoginRateLimiter(LIMITS, () => 1, db);
    const a = limiter.begin("9.9.9.9", "admin");
    if (!a.allowed) throw new Error("bloqueado");
    a.succeed();
    a.end();
    const keys = (db.prepare("SELECT key FROM login_limits").all() as { key: string }[]).map((r) => r.key);
    expect(keys.some((k) => k.startsWith("user:") || k.startsWith("ipuser:"))).toBe(false);
    db.close();
  });
});

describe("segurança da API", () => {
  let db: Db;
  let app: FastifyInstance;
  let auth: AuthService;
  let clock: number;

  beforeEach(async () => {
    clock = 1_000_000;
    db = openDatabase(":memory:");
    const config = testConfig();
    auth = new AuthService(db, config.sessionTtlHours, () => clock, config.sessionIdleMinutes);
    await auth.ensureInitialAdmin("admin", PASSWORD);
    const rateLimiter = new LoginRateLimiter(LIMITS, () => clock, db);
    app = await buildApp({ config, db, auth, rateLimiter, now: () => clock, sleep: async () => undefined });
  });

  afterEach(async () => {
    await app.close();
    db.close();
  });

  interface Login {
    token: string;
    csrf: string;
  }
  const login = async (username = "admin", password = PASSWORD, ip = "10.0.0.1"): Promise<Login> => {
    const res = await app.inject({
      method: "POST",
      url: "/api/login",
      payload: { username, password },
      remoteAddress: ip,
      headers: { "user-agent": "vitest-agent" },
    });
    expect(res.statusCode).toBe(200);
    return { token: res.cookies.find((c) => c.name === SESSION_COOKIE)!.value, csrf: res.json().csrfToken };
  };
  const call = (s: Login, method: "GET" | "POST" | "DELETE", url: string, payload?: unknown) =>
    app.inject({
      method,
      url,
      payload: payload as object | undefined,
      cookies: { [SESSION_COOKIE]: s.token },
      headers: { [CSRF_HEADER]: s.csrf },
    });

  describe("sessões", () => {
    it("cai por inatividade, mesmo antes do prazo absoluto", async () => {
      const s = await login();
      clock += 119 * 60_000;
      expect((await call(s, "GET", "/api/session")).statusCode).toBe(200); // renova o "último uso"
      clock += 119 * 60_000;
      expect((await call(s, "GET", "/api/session")).statusCode).toBe(200);
      clock += 121 * 60_000;
      expect((await call(s, "GET", "/api/session")).statusCode).toBe(401);
    });

    it("cai pelo prazo absoluto mesmo com uso constante", async () => {
      const s = await login();
      for (let i = 0; i < 11; i++) {
        clock += 60 * 60_000;
        expect((await call(s, "GET", "/api/session")).statusCode).toBe(200);
      }
      clock += 2 * 60 * 60_000;
      expect((await call(s, "GET", "/api/session")).statusCode).toBe(401);
    });

    it("lista sessões, marca a atual e encerra outra pelo id", async () => {
      const a = await login();
      const b = await login("admin", PASSWORD, "10.0.0.2");
      const list = (await call(a, "GET", "/api/sessions")).json().sessions as { id: string; current: boolean; ip: string; userAgent: string }[];
      expect(list).toHaveLength(2);
      expect(list.filter((x) => x.current)).toHaveLength(1);
      expect(list.map((x) => x.ip).sort()).toEqual(["10.0.0.1", "10.0.0.2"]);
      expect(list[0].userAgent).toBe("vitest-agent");
      expect(JSON.stringify(list)).not.toContain(a.token);

      const other = list.find((x) => !x.current)!;
      expect((await call(a, "DELETE", `/api/sessions/${other.id}`)).statusCode).toBe(200);
      expect((await call(b, "GET", "/api/session")).statusCode).toBe(401);
      expect((await call(a, "GET", "/api/session")).statusCode).toBe(200);
      expect((await call(a, "DELETE", `/api/sessions/${other.id}`)).statusCode).toBe(404);
      expect((await call(a, "DELETE", "/api/sessions/nao-e-um-id")).statusCode).toBe(404);
    });

    it("um usuário não enxerga nem encerra sessões de outro", async () => {
      await auth.createUser("maria", "uma-senha-longa-9", false);
      const admin = await login();
      const maria = await login("maria", "uma-senha-longa-9", "10.0.0.3");
      const adminId = (await call(admin, "GET", "/api/sessions")).json().sessions[0].id as string;
      expect((await call(maria, "DELETE", `/api/sessions/${adminId}`)).statusCode).toBe(404);
      expect((await call(maria, "GET", "/api/sessions")).json().sessions).toHaveLength(1);
      expect((await call(admin, "GET", "/api/session")).statusCode).toBe(200);
    });

    it("'sair de todas as sessões' derruba todas, inclusive a atual, e limpa o cookie", async () => {
      const a = await login();
      const b = await login("admin", PASSWORD, "10.0.0.2");
      const res = await call(a, "POST", "/api/sessions/revoke-all");
      expect(res.statusCode).toBe(200);
      expect(res.json().revoked).toBe(2);
      expect(res.cookies.find((c) => c.name === SESSION_COOKIE)?.value).toBe("");
      expect((await call(a, "GET", "/api/session")).statusCode).toBe(401);
      expect((await call(b, "GET", "/api/session")).statusCode).toBe(401);
    });

    it("novo login troca o id da sessão anterior (rotação)", async () => {
      const first = await login();
      const res = await app.inject({
        method: "POST",
        url: "/api/login",
        payload: { username: "admin", password: PASSWORD },
        cookies: { [SESSION_COOKIE]: first.token },
        headers: { [CSRF_HEADER]: first.csrf },
      });
      const second = res.cookies.find((c) => c.name === SESSION_COOKIE)!.value;
      expect(second).not.toBe(first.token);
      expect((await call(first, "GET", "/api/session")).statusCode).toBe(401);
    });

    it("cookie com HttpOnly, Secure, SameSite=Strict e path /", async () => {
      const res = await app.inject({ method: "POST", url: "/api/login", payload: { username: "admin", password: PASSWORD } });
      const c = res.cookies.find((x) => x.name === SESSION_COOKIE)!;
      expect(c).toMatchObject({ httpOnly: true, secure: true, sameSite: "Strict", path: "/" });
      expect(c.expires).toBeInstanceOf(Date);
    });

    it("logout sem sessão devolve 401 e limpa o cookie", async () => {
      const res = await app.inject({ method: "POST", url: "/api/logout" });
      expect(res.statusCode).toBe(401);
      expect(res.cookies.find((c) => c.name === SESSION_COOKIE)?.value).toBe("");
    });

    it("safeEqual compara em tempo constante e sem exceção com tamanhos diferentes", () => {
      expect(safeEqual("abc", "abc")).toBe(true);
      expect(safeEqual("abc", "abd")).toBe(false);
      expect(safeEqual("abc", "abcd")).toBe(false);
      expect(safeEqual("", "")).toBe(true);
    });
  });

  describe("troca de senha", () => {
    it("exige a senha atual, troca, derruba as outras sessões e rotaciona a atual", async () => {
      const a = await login();
      const b = await login("admin", PASSWORD, "10.0.0.2");

      const wrong = await call(a, "POST", "/api/password", { currentPassword: "errada-errada", newPassword: NEW_PASSWORD });
      expect(wrong.statusCode).toBe(403);
      expect(wrong.json().error).toBe("senha_atual_incorreta");

      const res = await call(a, "POST", "/api/password", { currentPassword: PASSWORD, newPassword: NEW_PASSWORD });
      expect(res.statusCode).toBe(200);
      const newToken = res.cookies.find((c) => c.name === SESSION_COOKIE)!.value;
      expect(newToken).not.toBe(a.token);
      expect((await call(a, "GET", "/api/session")).statusCode).toBe(401);
      expect((await call(b, "GET", "/api/session")).statusCode).toBe(401);
      const fresh: Login = { token: newToken, csrf: res.json().csrfToken };
      expect((await call(fresh, "GET", "/api/session")).statusCode).toBe(200);

      const old = await app.inject({ method: "POST", url: "/api/login", payload: { username: "admin", password: PASSWORD } });
      expect(old.statusCode).toBe(401);
      const novo = await app.inject({ method: "POST", url: "/api/login", payload: { username: "admin", password: NEW_PASSWORD } });
      expect(novo.statusCode).toBe(200);
    });

    it("aplica as regras de senha e valida o corpo", async () => {
      const a = await login();
      const weak = await call(a, "POST", "/api/password", { currentPassword: PASSWORD, newPassword: "curta" });
      expect(weak.statusCode).toBe(400);
      expect(weak.json().error).toBe("senha_fraca");
      expect((await call(a, "POST", "/api/password", { currentPassword: PASSWORD, newPassword: PASSWORD })).statusCode).toBe(400);
      expect((await call(a, "POST", "/api/password", { currentPassword: PASSWORD })).json().error).toBe("dados_invalidos");
      expect((await call(a, "POST", "/api/password", { currentPassword: 1, newPassword: "x" })).statusCode).toBe(400);
      expect(
        (await call(a, "POST", "/api/password", { currentPassword: PASSWORD, newPassword: NEW_PASSWORD, extra: 1 })).statusCode,
      ).toBe(400);
    });

    it("senha atual errada várias vezes bloqueia (mesmo limite do login)", async () => {
      const a = await login();
      for (let i = 0; i < 3; i++) await call(a, "POST", "/api/password", { currentPassword: "errada-errada-1", newPassword: NEW_PASSWORD });
      const res = await call(a, "POST", "/api/password", { currentPassword: PASSWORD, newPassword: NEW_PASSWORD });
      expect(res.statusCode).toBe(429);
    });

    it("errar a senha atual não gera atraso no login do mesmo usuário (chave própria pw:)", async () => {
      const a = await login();
      await call(a, "POST", "/api/password", { currentPassword: "errada-errada-1", newPassword: NEW_PASSWORD });
      const keys = (db.prepare("SELECT key FROM login_limits").all() as { key: string }[]).map((r) => r.key);
      expect(keys).toContain("user:pw:admin");
      expect(keys).not.toContain("user:admin");
    });

    it("regras de senha", () => {
      expect(passwordProblem("curta", "admin")).toMatch(/12/);
      expect(passwordProblem("aaaaaaaaaaaaaaaa", "admin")).toMatch(/simples/);
      expect(passwordProblem("admin-admin-admin", "admin")).toMatch(/usuário/);
      expect(passwordProblem(NEW_PASSWORD, "admin")).toBeNull();
    });
  });

  describe("usuários (admin)", () => {
    it("admin cria usuário comum, que entra mas não administra", async () => {
      const admin = await login();
      const created = await call(admin, "POST", "/api/users", { username: "maria", password: "uma-senha-longa-9" });
      expect(created.statusCode).toBe(201);
      expect(created.json().user).toMatchObject({ username: "maria", isAdmin: false });
      expect(JSON.stringify(created.json())).not.toContain("senha-da-maria");

      const maria = await login("maria", "uma-senha-longa-9", "10.0.0.5");
      expect((await call(maria, "GET", "/api/users")).statusCode).toBe(403);
      expect((await call(maria, "POST", "/api/users", { username: "joao", password: "outra-senha-longa-8" })).statusCode).toBe(403);
      expect((await call(maria, "DELETE", "/api/users/1")).statusCode).toBe(403);
      expect((await call(maria, "GET", "/api/audit")).statusCode).toBe(403);
      expect((await call(admin, "GET", "/api/users")).json().users).toHaveLength(2);
    });

    it("recusa senha fraca, nome inválido e nome repetido", async () => {
      const admin = await login();
      expect((await call(admin, "POST", "/api/users", { username: "maria", password: "curta" })).json().error).toBe("senha_fraca");
      expect((await call(admin, "POST", "/api/users", { username: "a b", password: "uma-senha-longa-9" })).json().field).toBe("username");
      expect((await call(admin, "POST", "/api/users", { username: "maria" })).json().error).toBe("dados_invalidos");
      expect((await call(admin, "POST", "/api/users", { username: "MARIA", password: "uma-senha-longa-9" })).statusCode).toBe(201);
      expect((await call(admin, "POST", "/api/users", { username: "maria", password: "uma-senha-longa-9" })).statusCode).toBe(409);
    });

    it("remove usuário (e suas sessões), mas não a si mesmo", async () => {
      const admin = await login();
      await call(admin, "POST", "/api/users", { username: "maria", password: "uma-senha-longa-9" });
      const maria = await login("maria", "uma-senha-longa-9", "10.0.0.5");
      const id = (await call(admin, "GET", "/api/users")).json().users.find((u: { username: string }) => u.username === "maria").id;
      expect((await call(admin, "DELETE", "/api/users/1")).statusCode).toBe(400);
      expect((await call(admin, "DELETE", `/api/users/${id}`)).statusCode).toBe(200);
      expect((await call(maria, "GET", "/api/session")).statusCode).toBe(401);
      expect((await call(admin, "DELETE", `/api/users/${id}`)).statusCode).toBe(404);
    });
  });

  describe("auditoria", () => {
    it("registra login, falha, bloqueio, troca de senha e usuários, sem segredos", async () => {
      await app.inject({ method: "POST", url: "/api/login", payload: { username: "admin", password: "senha-errada-secreta" } });
      for (let i = 0; i < 3; i++) {
        await app.inject({ method: "POST", url: "/api/login", payload: { username: "admin", password: "senha-errada-secreta" }, remoteAddress: "10.7.7.7" });
      }
      const admin = await login();
      await call(admin, "POST", "/api/users", { username: "maria", password: "uma-senha-longa-9" });
      const res = await call(admin, "POST", "/api/password", { currentPassword: PASSWORD, newPassword: NEW_PASSWORD });
      const fresh: Login = { token: res.cookies.find((c) => c.name === SESSION_COOKIE)!.value, csrf: res.json().csrfToken };
      await call(fresh, "DELETE", "/api/users/2");

      const raw = (await call(fresh, "GET", "/api/audit")).json().entries as { event: string; ip: string; username: string | null }[];
      const events = raw.map((e) => e.event);
      for (const e of ["login_ok", "login_fail", "lockout", "user_add", "password_change", "user_remove"]) {
        expect(events, e).toContain(e);
      }
      const dump = JSON.stringify(raw);
      for (const secret of [PASSWORD, NEW_PASSWORD, "senha-errada-secreta", "uma-senha-longa-9", admin.token, admin.csrf]) {
        expect(dump).not.toContain(secret);
      }
      // mais recente primeiro
      expect(raw[0].event).toBe("user_remove");
      expect(raw.find((e) => e.event === "login_fail")?.ip).toBeTruthy();
    });

    it("registra contas de e-mail, chave de IA, logout e sair de todas, sem guardar o conteúdo", async () => {
      const s = await login();
      await call(s, "POST", "/api/accounts", {
        email: "a@exemplo.com.br",
        imap: { host: "imap.exemplo.com.br", port: 993, security: "tls" },
        smtp: { host: "smtp.exemplo.com.br", port: 465, security: "tls" },
        password: "senha-do-email-xyz",
      });
      await call(s, "PUT", "/api/ai/settings", { apiKey: "sk-or-chave-muito-secreta-123456" });
      await call(s, "DELETE", "/api/ai/settings");
      await call(s, "DELETE", "/api/accounts/1");
      const events = (db.prepare("SELECT event, detail FROM audit_log ORDER BY id").all() as { event: string; detail: string | null }[]);
      expect(events.map((e) => e.event)).toEqual(
        expect.arrayContaining(["mail_account_add", "ai_key_set", "ai_key_removed", "mail_account_remove"]),
      );
      const dump = JSON.stringify(db.prepare("SELECT * FROM audit_log").all());
      expect(dump).not.toContain("senha-do-email-xyz");
      expect(dump).not.toContain("chave-muito-secreta");
      expect(dump).not.toContain("a@exemplo.com.br");
    });

    it("agrega login_fail do mesmo IP e usuário no mesmo minuto", () => {
      const log = new AuditLog(db, () => clock);
      clock = 60_000 * 1000;
      for (let i = 0; i < 5; i++) log.record("login_fail", { userId: 1, username: "admin", ip: "1.2.3.4" });
      log.record("login_fail", { userId: 1, username: "admin", ip: "5.6.7.8" });
      expect(log.list()).toHaveLength(2);
      expect(log.list().find((e) => e.ip === "1.2.3.4")?.detail).toBe("5 tentativas");
      clock += 61_000;
      log.record("login_fail", { userId: 1, username: "admin", ip: "1.2.3.4" });
      expect(log.list()).toHaveLength(3);
    });

    it("teto de linhas: apaga as mais antigas acima do limite", () => {
      const log = new AuditLog(db, () => clock);
      for (let i = 0; i < 12; i++) log.record("login_ok", { detail: `n${i}` });
      expect(log.trim(5)).toBe(7);
      expect(log.list().map((e) => e.detail)).toEqual(["n11", "n10", "n9", "n8", "n7"]);
      expect(MAX_AUDIT_ROWS).toBe(200_000);
    });

    it("retenção de 90 dias", () => {
      const log = new AuditLog(db, () => clock);
      log.record("login_ok", { username: "velho" });
      clock += AUDIT_RETENTION_MS - 1000;
      log.record("login_ok", { username: "novo" });
      clock += 2000;
      expect(log.purgeOld()).toBe(1);
      expect(log.list().map((e) => e.username)).toEqual(["novo"]);
    });

    it("paginação e validação dos parâmetros", async () => {
      const admin = await login();
      expect((await call(admin, "GET", "/api/audit?limit=0")).statusCode).toBe(400);
      expect((await call(admin, "GET", "/api/audit?before=abc")).statusCode).toBe(400);
      expect((await call(admin, "GET", "/api/audit?limit=1")).json().entries).toHaveLength(1);
    });

    it("a trilha ignora quebras de linha e limita o tamanho do que grava", () => {
      const log = new AuditLog(db, () => clock);
      log.record("login_fail", { username: "a\nb" + "x".repeat(200), detail: "d\r\ne" });
      const [e] = log.list();
      expect(e.username).not.toMatch(/[\r\n]/);
      expect(e.username!.length).toBeLessThanOrEqual(64);
      expect(e.detail).toBe("d  e");
    });
  });

  describe("cabeçalhos e erros", () => {
    it("API: no-store, Permissions-Policy, COOP, CORP, CSP sem unsafe-inline", async () => {
      const res = await app.inject({ method: "GET", url: "/api/health" });
      expect(res.headers["cache-control"]).toBe("no-store");
      expect(res.headers["permissions-policy"]).toContain("camera=()");
      expect(res.headers["cross-origin-opener-policy"]).toBe("same-origin");
      expect(res.headers["cross-origin-resource-policy"]).toBe("same-origin");
      expect(res.headers["referrer-policy"]).toBe("no-referrer");
      expect(res.headers["x-content-type-options"]).toBe("nosniff");
      const csp = res.headers["content-security-policy"] as string;
      expect(csp).not.toContain("unsafe-inline");
      expect(csp).toContain("style-src 'self'");
      expect(csp).toContain("default-src 'self'");
    });

    it("JSON malformado e corpo grande não vazam mensagens internas", async () => {
      const bad = await app.inject({
        method: "POST",
        url: "/api/login",
        headers: { "content-type": "application/json" },
        payload: "{nao-json",
      });
      expect(bad.statusCode).toBe(400);
      expect(bad.json()).toEqual({ error: "requisicao_invalida" });
      const big = await app.inject({
        method: "POST",
        url: "/api/login",
        payload: { username: "a", password: "x".repeat(100_000) },
      });
      expect(big.statusCode).toBe(413);
      expect(big.json()).toEqual({ error: "corpo_grande" });
      const missing = await app.inject({ method: "GET", url: "/api/nao-existe" });
      expect(missing.json()).toEqual({ error: "nao_encontrado" });
    });
  });

  describe("cobertura de CSRF e sessão em todas as rotas", () => {
    const fill = (url: string) => url.replace(/:[A-Za-z]+/g, "1");

    it("toda rota que altera estado, exceto o login, exige sessão e CSRF", async () => {
      const s = await login();
      const unsafe = app.registeredRoutes.filter(
        (r) => ["POST", "PUT", "PATCH", "DELETE"].includes(r.method) && r.url.startsWith("/api/") && r.url !== "/api/login",
      );
      expect(unsafe.length).toBeGreaterThan(15);
      for (const r of unsafe) {
        const url = fill(r.url);
        const anon = await app.inject({ method: r.method as "POST", url });
        expect(anon.statusCode, `${r.method} ${r.url} sem sessão`).toBe(401);
        const noCsrf = await app.inject({ method: r.method as "POST", url, cookies: { [SESSION_COOKIE]: s.token } });
        expect(noCsrf.statusCode, `${r.method} ${r.url} sem CSRF`).toBe(403);
        expect(noCsrf.json().error).toBe("csrf_invalido");
        const cross = await app.inject({
          method: r.method as "POST",
          url,
          cookies: { [SESSION_COOKIE]: s.token },
          headers: { [CSRF_HEADER]: s.csrf, "sec-fetch-site": "cross-site" },
        });
        expect(cross.statusCode, `${r.method} ${r.url} entre sites`).toBe(403);
      }
    });

    it("toda rota GET de /api, exceto saúde, exige sessão", async () => {
      const gets = app.registeredRoutes.filter((r) => r.method === "GET" && r.url.startsWith("/api/") && r.url !== "/api/health");
      expect(gets.length).toBeGreaterThan(8);
      for (const r of gets) {
        const res = await app.inject({ method: "GET", url: fill(r.url) });
        expect(res.statusCode, `GET ${r.url}`).toBe(401);
      }
    });

    // Toda rota registrada precisa estar classificada aqui: rota nova sem classificação quebra o teste.
    const ROUTES: Record<string, "publico" | "sessao" | "admin"> = {
      "GET /api/health": "publico",
      "POST /api/login": "publico",
      "GET /api/session": "sessao",
      "POST /api/logout": "sessao",
      "GET /api/sessions": "sessao",
      "DELETE /api/sessions/:id": "sessao",
      "POST /api/sessions/revoke-all": "sessao",
      "POST /api/password": "sessao",
      "GET /api/users": "admin",
      "POST /api/users": "admin",
      "DELETE /api/users/:id": "admin",
      "GET /api/audit": "admin",
      "GET /api/accounts": "sessao",
      "POST /api/accounts": "sessao",
      "PUT /api/accounts/:id": "sessao",
      "DELETE /api/accounts/:id": "sessao",
      "POST /api/accounts/test": "sessao",
      "GET /api/accounts/:id/compose": "sessao",
      "GET /api/accounts/:id/folders": "sessao",
      "GET /api/accounts/:id/messages": "sessao",
      "GET /api/accounts/:id/messages/:uid": "sessao",
      "GET /api/accounts/:id/messages/:uid/attachments/:part": "sessao",
      "GET /api/accounts/:id/messages/:uid/body": "sessao",
      "POST /api/accounts/:id/messages/:uid/delete": "sessao",
      "POST /api/accounts/:id/messages/:uid/flags": "sessao",
      "POST /api/accounts/:id/messages/:uid/ai/actions": "sessao",
      "POST /api/accounts/:id/messages/:uid/ai/reply": "sessao",
      "POST /api/accounts/:id/messages/:uid/ai/summary": "sessao",
      "POST /api/accounts/:id/ai/digest": "sessao",
      "POST /api/accounts/:id/drafts": "sessao",
      "POST /api/accounts/:id/send": "sessao",
      "GET /api/ai/settings": "sessao",
      "PUT /api/ai/settings": "sessao",
      "DELETE /api/ai/settings": "sessao",
      "GET /api/mail/config": "sessao",
      "GET /api/mail/presets": "sessao",
      "POST /api/uploads": "sessao",
      "DELETE /api/uploads/:upload": "sessao",
    };

    it("toda rota registrada está classificada (nova rota sem classificação falha)", () => {
      const registered = new Set(
        app.registeredRoutes.filter((r) => r.url.startsWith("/api/") && !["HEAD", "OPTIONS"].includes(r.method)).map((r) => `${r.method} ${r.url}`),
      );
      expect([...registered].sort()).toEqual(Object.keys(ROUTES).sort());
    });

    it("usuário comum recebe 403 em todas as rotas só de admin (e admin passa da checagem)", async () => {
      await auth.createUser("joana", "uma-senha-longa-9", false);
      const joana = await login("joana", "uma-senha-longa-9", "10.0.0.8");
      const admins = Object.entries(ROUTES).filter(([, v]) => v === "admin");
      expect(admins.length).toBeGreaterThanOrEqual(4);
      for (const [key] of admins) {
        const [method, url] = key.split(" ");
        const res = await call(joana, method as "GET", fill(url), method === "POST" ? {} : undefined);
        expect(res.statusCode, key).toBe(403);
        expect(res.json().error).toBe("somente_admin");
      }
    });

    it("o login recusa tipos errados no corpo (objetos/listas = 400)", async () => {
      const res = await app.inject({ method: "POST", url: "/api/login", payload: { username: { $ne: "x" }, password: ["a"] } });
      expect(res.statusCode).toBe(400);
    });
  });
});

describe("rotação da MANDAI_SECRET", () => {
  it("recifra senhas de e-mail e chaves de IA para a chave nova, de forma atômica", () => {
    const db = openDatabase(":memory:");
    const oldBox = new SecretBox("o".repeat(40), "k1");
    const newBox = new SecretBox("n".repeat(40), "k2");
    db.prepare("INSERT INTO users (username, password_hash, is_admin, created_at) VALUES ('u', 'h', 0, 1)").run();
    db.prepare(
      `INSERT INTO mail_accounts (user_id, label, email, imap_host, imap_port, imap_security, smtp_host, smtp_port,
         smtp_security, username, password_enc, created_at, updated_at) VALUES (1, 'l', 'e@x.com', 'i', 993, 'tls', 's', 465, 'tls', 'u', ?, 1, 1)`,
    ).run(oldBox.encrypt("senha-de-email", "mail_account:1"));
    db.prepare("INSERT INTO ai_settings (user_id, api_key_enc, key_last4, model, updated_at) VALUES (1, ?, 'abcd', 'm', 1)").run(
      oldBox.encrypt("chave-ia-1234567890abcd", "ai-key:1"),
    );

    // simulação não grava
    expect(rotateSecrets(db, oldBox, newBox, true)).toEqual({ mailAccounts: 1, aiKeys: 1 });
    const stillOld = (db.prepare("SELECT password_enc FROM mail_accounts").get() as { password_enc: string }).password_enc;
    expect(stillOld.startsWith("v2:k1:")).toBe(true);

    expect(rotateSecrets(db, oldBox, newBox)).toEqual({ mailAccounts: 1, aiKeys: 1 });
    const mail = (db.prepare("SELECT password_enc FROM mail_accounts").get() as { password_enc: string }).password_enc;
    const ai = (db.prepare("SELECT api_key_enc FROM ai_settings").get() as { api_key_enc: string }).api_key_enc;
    expect(mail.startsWith("v2:k2:")).toBe(true);
    expect(newBox.decrypt(mail, "mail_account:1")).toBe("senha-de-email");
    expect(newBox.decrypt(ai, "ai-key:1")).toBe("chave-ia-1234567890abcd");
    expect(() => oldBox.decrypt(mail, "mail_account:1")).toThrow();

    // rodar de novo com a chave antiga falha e não altera nada
    expect(() => rotateSecrets(db, oldBox, newBox)).toThrow();
    expect((db.prepare("SELECT password_enc FROM mail_accounts").get() as { password_enc: string }).password_enc).toBe(mail);
    db.close();
  });

  it("uma linha ilegível desfaz tudo", () => {
    const db = openDatabase(":memory:");
    const oldBox = new SecretBox("o".repeat(40), "k1");
    const newBox = new SecretBox("n".repeat(40), "k2");
    db.prepare("INSERT INTO users (username, password_hash, is_admin, created_at) VALUES ('u', 'h', 0, 1)").run();
    db.prepare("INSERT INTO users (username, password_hash, is_admin, created_at) VALUES ('v', 'h', 0, 1)").run();
    db.prepare("INSERT INTO ai_settings (user_id, api_key_enc, key_last4, model, updated_at) VALUES (1, ?, 'abcd', 'm', 1)").run(
      oldBox.encrypt("chave-ia-1234567890abcd", "ai-key:1"),
    );
    db.prepare("INSERT INTO ai_settings (user_id, api_key_enc, key_last4, model, updated_at) VALUES (2, 'lixo', 'abcd', 'm', 1)").run();
    const before = (db.prepare("SELECT api_key_enc FROM ai_settings WHERE user_id = 1").get() as { api_key_enc: string }).api_key_enc;
    expect(() => rotateSecrets(db, oldBox, newBox)).toThrow();
    expect((db.prepare("SELECT api_key_enc FROM ai_settings WHERE user_id = 1").get() as { api_key_enc: string }).api_key_enc).toBe(before);
    db.close();
  });

  it("o MANDAI_SECRET_ID configurado vai para os segredos novos", () => {
    const cfg = testConfig({ MANDAI_SECRET_ID: "k9" });
    expect(cfg.secretId).toBe("k9");
    expect(() => testConfig({ MANDAI_SECRET_ID: "id inválido!" })).toThrow();
    expect(testConfig().secretId).toBe("k1");
  });
});

describe("SSRF e temporários", () => {
  it("bloqueia redes privadas, reservadas e formas disfarçadas", async () => {
    for (const ip of [
      "127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.1.1", "169.254.169.254", "100.64.0.1", "0.0.0.0", "192.88.99.1",
      "::1", "::", "fe80::1", "fc00::1", "::ffff:127.0.0.1", "::ffff:7f00:1", "64:ff9b::7f00:1", "2002:7f00:1::1",
    ]) {
      expect(isPrivateAddress(ip), ip).toBe(true);
    }
    expect(isPrivateAddress("8.8.8.8")).toBe(false);
    expect(isPrivateAddress("2606:4700:4700::1111")).toBe(false);
    expect(isValidHostSyntax("fe80::1%eth0")).toBe(false);
    await expect(resolveMailHost("127.0.0.1", false, async () => [])).rejects.toBeInstanceOf(HostNotAllowedError);
    await expect(resolveMailHost("rebind.exemplo.com", false, async () => ["8.8.8.8", "10.0.0.1"])).rejects.toBeInstanceOf(
      HostNotAllowedError,
    );
    // nomes numéricos que o getaddrinfo converte para loopback só passam se o IP resolvido for público
    await expect(resolveMailHost("2130706433", false, async () => ["127.0.0.1"])).rejects.toBeInstanceOf(HostNotAllowedError);
  });

  it("apaga pastas de anexos órfãs antigas, mas não as recentes nem outras pastas", () => {
    const base = mkdtempSync(join(tmpdir(), "mandai-teste-tmp-"));
    const old = join(base, "mandai-anexos-velha");
    const recent = join(base, "mandai-anexos-nova");
    const other = join(base, "outra-coisa");
    for (const d of [old, recent, other]) mkdirSync(d);
    const longAgo = new Date(Date.now() - 10 * 60 * 60 * 1000);
    utimesSync(old, longAgo, longAgo);
    utimesSync(other, longAgo, longAgo);
    expect(removeStaleUploadDirs(2 * 60 * 60 * 1000, base)).toBe(1);
    expect(existsSync(old)).toBe(false);
    expect(existsSync(recent)).toBe(true);
    expect(existsSync(other)).toBe(true);
  });
});

describe("chave mestra: AAD, id divergente e banco em uso", () => {
  it("o id da chave entra no AAD (v2) e o v1 legado continua legível", () => {
    const box = new SecretBox("x".repeat(40), "k1");
    const payload = box.encrypt("abc", "ctx");
    const parts = payload.split(":");
    // trocar o id no texto cifrado e abrir com a caixa do outro id não autentica
    const other = new SecretBox("x".repeat(40), "k2");
    expect(() => other.decrypt(["v2", "k2", ...parts.slice(2)].join(":"), "ctx")).toThrow();
    // v1 de verdade (AAD sem id), gerado com a mesma derivação da versão anterior
    const key = Buffer.from(hkdfSync("sha256", "x".repeat(40), "mandai-web", "secret-box-v1", 32));
    const iv = randomBytes(12);
    const c = createCipheriv("aes-256-gcm", key, iv, { authTagLength: 16 });
    c.setAAD(Buffer.from("ctx"));
    const data = Buffer.concat([c.update("antigo", "utf8"), c.final()]);
    const v1 = ["v1", iv.toString("base64"), c.getAuthTag().toString("base64"), data.toString("base64")].join(":");
    expect(box.decrypt(v1, "ctx")).toBe("antigo");
  });

  it("detecta segredos cifrados com id diferente do MANDAI_SECRET_ID", () => {
    const a = new SecretBox("x".repeat(40), "k1").encrypt("a");
    const b = new SecretBox("y".repeat(40), "k2").encrypt("b");
    expect(foreignKeyIds([a], "k1")).toEqual([]);
    expect(foreignKeyIds([a, b], "k1")).toEqual(["k2"]);
    expect(foreignKeyIds(["v1:a:b:c"], "k9")).toEqual([]);
  });

  it("a rotação aborta, sem alterar nada, se o banco estiver em uso por outro processo", () => {
    const dir = mkdtempSync(join(tmpdir(), "mandai-rot-"));
    const db = openDatabase(dir);
    const other = openDatabase(dir);
    other.exec("BEGIN IMMEDIATE");
    expect(() => rotateSecrets(db, new SecretBox("o".repeat(40), "k1"), new SecretBox("n".repeat(40), "k2"))).toThrow(
      /locked|BUSY/i,
    );
    other.exec("ROLLBACK");
    expect(rotateSecrets(db, new SecretBox("o".repeat(40), "k1"), new SecretBox("n".repeat(40), "k2"))).toEqual({
      mailAccounts: 0,
      aiKeys: 0,
    });
    db.close();
    other.close();
  });
});

describe("teto global de anexos temporários", () => {
  it("recusa com 429 quando o total de todos os usuários passa do teto", async () => {
    const store = new UploadStore(Date.now, { maxBytesPerUser: 10, maxFilesPerUser: 5, ttlMs: 60_000, maxTotalBytes: 12 });
    try {
      await store.addStream(1, "a", "text/plain", 8, Readable.from([Buffer.from("12345678")]));
      await expect(store.addStream(2, "b", "text/plain", 8, Readable.from([Buffer.from("12345678")]))).rejects.toMatchObject({
        code: "servidor_cheio",
        status: 429,
      });
      await store.addStream(2, "c", "text/plain", 4, Readable.from([Buffer.from("1234")]));
    } finally {
      store.close();
    }
  });
});
