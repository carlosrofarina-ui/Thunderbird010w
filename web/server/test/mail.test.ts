import type { FastifyInstance } from "fastify";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { buildApp, CSRF_HEADER, SESSION_COOKIE } from "../src/app.js";
import { AuthService } from "../src/auth.js";
import { loadConfig } from "../src/config.js";
import { SecretBox } from "../src/crypto.js";
import { openDatabase, type Db } from "../src/db.js";
import { AccountStore, validateAccountInput, type AccountInput } from "../src/mail/accounts.js";
import { hasAttachments, toMailError } from "../src/mail/client.js";
import { HostNotAllowedError, isPrivateAddress, resolveMailHost } from "../src/mail/hosts.js";
import { ConnectionSlots, WindowCounter } from "../src/mail/limits.js";

const PASSWORD = "senha-forte-123";

const sampleInput = (overrides: Partial<AccountInput> = {}): AccountInput => ({
  label: "Trabalho",
  email: "ana@exemplo.com.br",
  username: "ana@exemplo.com.br",
  password: "segredo-do-email",
  imap: { host: "imap.exemplo.com.br", port: 993, security: "tls" },
  smtp: { host: "smtp.exemplo.com.br", port: 465, security: "tls" },
  ...overrides,
});

describe("proteção contra SSRF", () => {
  it.each([
    "127.0.0.1",
    "10.1.2.3",
    "172.20.0.5",
    "192.168.0.10",
    "169.254.169.254",
    "100.64.1.1",
    "0.0.0.0",
    "::1",
    "::",
    "fe80::1",
    "fd00::1",
    "::ffff:127.0.0.1",
    "::ffff:7f00:1",
    "64:ff9b::a00:1",
    // IPv4-compatível (::/96), 6to4 (2002::/16) e Teredo (2001::/32) embutem IPv4 arbitrário.
    "::a00:1",
    "::10.0.0.1",
    "::8.8.8.8",
    "2002:0a00:0001::1",
    "2002:0808:0808::1",
    "2001:0:4136:e378:8000:63bf:3fff:fdd2",
    "não-é-ip",
  ])("bloqueia %s", (ip) => {
    expect(isPrivateAddress(ip)).toBe(true);
  });

  it.each(["8.8.8.8", "142.250.0.1", "2607:f8b0:4004:800::200e", "2001:4860:4860::8888", "::ffff:8.8.8.8"])(
    "permite %s",
    (ip) => {
      expect(isPrivateAddress(ip)).toBe(false);
    },
  );

  it("recusa nome que resolve para IP privado e conecta no IP verificado com SNI", async () => {
    await expect(resolveMailHost("interno.exemplo", false, async () => ["10.0.0.5"])).rejects.toBeInstanceOf(
      HostNotAllowedError,
    );
    await expect(
      resolveMailHost("misto.exemplo", false, async () => ["8.8.8.8", "127.0.0.1"]),
    ).rejects.toBeInstanceOf(HostNotAllowedError);
    await expect(resolveMailHost("imap.gmail.com", false, async () => ["142.250.0.1"])).resolves.toEqual({
      addresses: ["142.250.0.1"],
      servername: "imap.gmail.com",
    });
    await expect(resolveMailHost("localhost", true, async () => ["127.0.0.1"])).resolves.toMatchObject({
      addresses: ["127.0.0.1"],
    });
  });

  it("tenta todos os IPs resolvidos, IPv4 primeiro e sem repetir", async () => {
    const r = await resolveMailHost(
      "imap.exemplo.com",
      false,
      async () => ["2607:f8b0:4004:800::200e", "142.250.0.1", "142.250.0.2", "142.250.0.1"],
    );
    expect(r.addresses).toEqual(["142.250.0.1", "142.250.0.2", "2607:f8b0:4004:800::200e"]);
  });

  it("tenta no máximo 3 IPs", async () => {
    const many = Array.from({ length: 20 }, (_, i) => `142.250.0.${i + 1}`);
    const r = await resolveMailHost("imap.exemplo.com", false, async () => many);
    expect(r.addresses).toEqual(["142.250.0.1", "142.250.0.2", "142.250.0.3"]);
  });
});

describe("limites de conexão", () => {
  it("respeita o teto por usuário e o global, e libera uma vez só", () => {
    const slots = new ConnectionSlots({ perUser: 2, global: 3 });
    const a1 = slots.acquire(1);
    const a2 = slots.acquire(1);
    expect(a1 && a2).toBeTruthy();
    expect(slots.acquire(1)).toBeNull();
    const b1 = slots.acquire(2, 1);
    expect(b1).toBeTruthy();
    expect(slots.acquire(3)).toBeNull(); // global cheio
    a1!();
    a1!(); // liberar duas vezes não conta duas
    expect(slots.acquire(3)).toBeTruthy();
    expect(slots.acquire(3)).toBeNull();
  });

  it("janela por chave conta e libera depois do tempo", () => {
    let t = 0;
    const w = new WindowCounter(2, 60_000, () => t);
    expect(w.hit("s")).toBe(0);
    expect(w.hit("s")).toBe(0);
    expect(w.hit("s")).toBe(60);
    expect(w.hit("outra")).toBe(0);
    t = 60_000;
    expect(w.hit("s")).toBe(0);
  });
});

describe("validação da conta", () => {
  it("normaliza e aceita dados válidos", () => {
    const r = validateAccountInput({ ...sampleInput(), email: " Ana@Exemplo.com.br ", label: "", username: "" }, true);
    expect(r).toMatchObject({ ok: true, value: { email: "ana@exemplo.com.br", label: "ana@exemplo.com.br" } });
  });

  it.each([
    [{ email: "sem-arroba" }, "email"],
    [{ password: "" }, "password"],
    [{ imap: { host: "imap.x.com", port: 0, security: "tls" } }, "imap"],
    [{ imap: { host: "bad host", port: 993, security: "tls" } }, "imap"],
    [{ smtp: { host: "smtp.x.com", port: 465, security: "plain" } }, "smtp"],
  ])("recusa %j", (patch, field) => {
    expect(validateAccountInput({ ...sampleInput(), ...patch }, true)).toEqual({ ok: false, field });
  });

  it("na edição a senha pode ficar vazia", () => {
    expect(validateAccountInput({ ...sampleInput(), password: "" }, false).ok).toBe(true);
  });
});

describe("AccountStore", () => {
  let db: Db;
  let store: AccountStore;

  beforeEach(() => {
    db = openDatabase(":memory:");
    db.prepare("INSERT INTO users (username, password_hash, is_admin, created_at) VALUES ('u1','x',1,0), ('u2','x',0,0)").run();
    store = new AccountStore(db, new SecretBox("k".repeat(40)));
  });
  afterEach(() => db.close());

  it("guarda a senha cifrada e nunca a devolve na versão pública", () => {
    const acc = store.create(1, sampleInput());
    expect(JSON.stringify(acc)).not.toContain("segredo-do-email");
    const raw = db.prepare("SELECT password_enc FROM mail_accounts WHERE id = ?").get(acc.id) as { password_enc: string };
    expect(raw.password_enc).toMatch(/^v2:k1:/);
    expect(raw.password_enc).not.toContain("segredo");
    expect(store.getWithSecret(1, acc.id)?.password).toBe("segredo-do-email");
  });

  it("senha copiada para outra conta não decifra (AAD com o id)", () => {
    const a = store.create(1, sampleInput());
    const b = store.create(1, sampleInput({ password: "outra" }));
    const encA = (db.prepare("SELECT password_enc FROM mail_accounts WHERE id = ?").get(a.id) as { password_enc: string })
      .password_enc;
    db.prepare("UPDATE mail_accounts SET password_enc = ? WHERE id = ?").run(encA, b.id);
    expect(() => store.getWithSecret(1, b.id)).toThrow();
  });

  it("isola contas por usuário e mantém a senha quando a edição vem vazia", () => {
    const acc = store.create(1, sampleInput());
    expect(store.get(2, acc.id)).toBeUndefined();
    expect(store.update(2, acc.id, sampleInput())).toBeUndefined();
    expect(store.delete(2, acc.id)).toBe(false);
    store.update(1, acc.id, sampleInput({ label: "Novo", password: "" }));
    expect(store.getWithSecret(1, acc.id)).toMatchObject({ label: "Novo", password: "segredo-do-email" });
  });
});

describe("mensagens de erro", () => {
  it("traduz falhas comuns sem repetir a resposta do servidor", () => {
    expect(toMailError({ authenticationFailed: true, message: "senha X errada" }, "IMAP").code).toBe("autenticacao");
    expect(toMailError({ code: "EAUTH" }, "SMTP").userMessage).toContain("senha de app");
    expect(toMailError({ code: "ECONNREFUSED" }, "IMAP").code).toBe("conexao_recusada");
    expect(toMailError({ code: "ETIMEDOUT" }, "IMAP").code).toBe("tempo_esgotado");
    expect(toMailError({ code: "DEPTH_ZERO_SELF_SIGNED_CERT" }, "IMAP").code).toBe("tls");
    expect(toMailError(new HostNotAllowedError(), "IMAP").code).toBe("host_nao_permitido");
    const generic = toMailError(new Error("resposta com segredo-do-email"), "IMAP");
    expect(generic.userMessage).not.toContain("segredo");
  });
});

describe("detecção de anexos", () => {
  it("reconhece anexos e ignora corpo e imagens inline", () => {
    expect(
      hasAttachments({
        type: "multipart/mixed",
        childNodes: [
          { type: "text/plain" },
          { type: "application/pdf", disposition: "attachment", dispositionParameters: { filename: "a.pdf" } },
        ],
      }),
    ).toBe(true);
    expect(
      hasAttachments({
        type: "multipart/related",
        childNodes: [{ type: "text/html" }, { type: "image/png", disposition: "inline", parameters: { name: "logo.png" } }],
      }),
    ).toBe(false);
    expect(hasAttachments({ type: "text/plain" })).toBe(false);
  });
});

describe("API de contas", () => {
  let db: Db;
  let app: FastifyInstance;
  let cookie: string;
  let csrf: string;

  beforeEach(async () => {
    db = openDatabase(":memory:");
    const config = loadConfig({ MANDAI_SECRET: "s".repeat(40), MANDAI_CLIENT_DIR: "/nao/existe" });
    const auth = new AuthService(db, config.sessionTtlHours);
    await auth.ensureInitialAdmin("admin", PASSWORD);
    app = await buildApp({
      config,
      db,
      auth,
      mail: { resolver: async () => ["10.0.0.9"], connectionTimeoutMs: 2000, socketTimeoutMs: 2000 },
    });
    const res = await app.inject({
      method: "POST",
      url: "/api/login",
      payload: { username: "admin", password: PASSWORD },
    });
    cookie = res.cookies.find((c) => c.name === SESSION_COOKIE)!.value;
    csrf = res.json().csrfToken;
  });
  afterEach(async () => {
    await app.close();
    db.close();
  });

  const call = (method: "GET" | "POST" | "PUT" | "DELETE", url: string, payload?: unknown, withCsrf = true) =>
    app.inject({
      method,
      url,
      payload: payload as object | undefined,
      cookies: { [SESSION_COOKIE]: cookie },
      headers: withCsrf ? { [CSRF_HEADER]: csrf } : {},
    });

  it("exige sessão", async () => {
    for (const url of ["/api/accounts", "/api/mail/presets", "/api/accounts/1/folders", "/api/accounts/1/messages"]) {
      expect((await app.inject({ method: "GET", url })).statusCode).toBe(401);
    }
    expect((await app.inject({ method: "POST", url: "/api/accounts", payload: sampleInput() })).statusCode).toBe(401);
  });

  it("exige CSRF para criar, editar, apagar e testar", async () => {
    expect((await call("POST", "/api/accounts", sampleInput(), false)).statusCode).toBe(403);
    expect((await call("POST", "/api/accounts/test", sampleInput(), false)).statusCode).toBe(403);
    expect((await call("DELETE", "/api/accounts/1", undefined, false)).statusCode).toBe(403);
  });

  it("cria, lista, edita e apaga sem nunca devolver a senha", async () => {
    const created = await call("POST", "/api/accounts", sampleInput());
    expect(created.statusCode).toBe(201);
    expect(created.body).not.toContain("segredo-do-email");
    const id = created.json().account.id as number;

    const list = await call("GET", "/api/accounts");
    expect(list.json().accounts).toHaveLength(1);
    expect(list.body).not.toContain("segredo");

    const updated = await call("PUT", `/api/accounts/${id}`, { ...sampleInput(), label: "Pessoal", password: "" });
    expect(updated.json().account.label).toBe("Pessoal");

    expect((await call("DELETE", `/api/accounts/${id}`)).statusCode).toBe(200);
    expect((await call("GET", "/api/accounts")).json().accounts).toHaveLength(0);
  });

  it("recusa conexão sem criptografia fora dos testes", async () => {
    const res = await call("POST", "/api/accounts", sampleInput({ imap: { host: "imap.x.com", port: 143, security: "none" } }));
    expect(res.statusCode).toBe(400);
    expect(res.json().field).toBe("security");
  });

  it("testar conexão recusa host que resolve para rede interna, sem conectar nem ecoar a senha", async () => {
    const res = await call("POST", "/api/accounts/test", sampleInput());
    expect(res.statusCode).toBe(200);
    const body = res.json();
    expect(body.ok).toBe(false);
    expect(body.imap).toMatchObject({ ok: false, code: "host_nao_permitido" });
    expect(body.smtp).toMatchObject({ ok: false, code: "host_nao_permitido" });
    expect(res.body).not.toContain("segredo-do-email");
  });

  it("pastas de conta com host interno devolvem erro claro", async () => {
    const id = (await call("POST", "/api/accounts", sampleInput())).json().account.id;
    const res = await call("GET", `/api/accounts/${id}/folders`);
    expect(res.statusCode).toBe(502);
    expect(res.json().error).toBe("host_nao_permitido");
  });

  it("valida parâmetros da lista e conta de outro id", async () => {
    const id = (await call("POST", "/api/accounts", sampleInput())).json().account.id;
    expect((await call("GET", `/api/accounts/${id}/messages?pageSize=1000`)).statusCode).toBe(400);
    expect((await call("GET", `/api/accounts/${id}/messages?before=0`)).statusCode).toBe(400);
    expect((await call("GET", `/api/accounts/${id}/messages?uidValidity=abc`)).statusCode).toBe(400);
    expect((await call("GET", `/api/accounts/${id}/messages?folder=${encodeURIComponent("INBOX\r\nX")}`)).statusCode).toBe(
      400,
    );
    expect((await call("GET", `/api/accounts/999/messages`)).statusCode).toBe(404);
  });

  it("devolve os provedores prontos", async () => {
    const ids = (await call("GET", "/api/mail/presets")).json().presets.map((p: { id: string }) => p.id);
    expect(ids).toEqual(["gmail", "outlook", "yahoo", "uol", "terra"]);
  });

  it("informa à tela o que o servidor aceita", async () => {
    expect((await call("GET", "/api/mail/config")).json()).toEqual({
      allowInsecure: false,
      imapPorts: [143, 993],
      smtpPorts: [25, 465, 587, 2525],
    });
  });

  it("só aceita as portas padrão de IMAP e SMTP", async () => {
    const badImap = await call("POST", "/api/accounts", sampleInput({ imap: { host: "imap.x.com", port: 22, security: "tls" } }));
    expect(badImap.json().field).toBe("imap_port");
    const badSmtp = await call("POST", "/api/accounts", sampleInput({ smtp: { host: "smtp.x.com", port: 993, security: "tls" } }));
    expect(badSmtp.json().field).toBe("smtp_port");
    const badTest = await call("POST", "/api/accounts/test", sampleInput({ imap: { host: "imap.x.com", port: 6379, security: "tls" } }));
    expect(badTest.statusCode).toBe(400);
  });

  it("senha guardada só vale para o mesmo destino (editar e testar)", async () => {
    const id = (await call("POST", "/api/accounts", sampleInput())).json().account.id;
    const moved = { ...sampleInput(), password: "", imap: { host: "imap.atacante.com", port: 993, security: "tls" } };
    const put = await call("PUT", `/api/accounts/${id}`, moved);
    expect(put.statusCode).toBe(400);
    expect(put.json().field).toBe("password_reuse");
    const test = await call("POST", "/api/accounts/test", { ...moved, id });
    expect(test.statusCode).toBe(400);
    expect(test.json().field).toBe("password_reuse");
    for (const patch of [
      { username: "outro@exemplo.com.br" },
      { smtp: { host: "smtp.exemplo.com.br", port: 587, security: "starttls" } },
      { imap: { host: "imap.exemplo.com.br", port: 143, security: "starttls" } },
    ]) {
      const res = await call("PUT", `/api/accounts/${id}`, { ...sampleInput(), password: "", ...patch });
      expect(res.json().field).toBe("password_reuse");
    }
    // Mesmo destino: pode manter a senha; destino novo com senha nova: pode.
    expect((await call("PUT", `/api/accounts/${id}`, { ...sampleInput(), label: "X", password: "" })).statusCode).toBe(200);
    expect((await call("PUT", `/api/accounts/${id}`, { ...moved, password: "nova" })).statusCode).toBe(200);
    // Destino igual ao salvo (que agora é o "moved") sem senha: usa a guardada no teste (chega no SSRF, não no 400).
    const ok = await call("POST", "/api/accounts/test", { ...moved, id });
    expect(ok.statusCode).toBe(200);
  });

  it("limita testes de conexão por usuário (10/min), mesmo abrindo outra sessão", async () => {
    for (let i = 0; i < 10; i++) {
      expect((await call("POST", "/api/accounts/test", sampleInput())).statusCode).toBe(200);
    }
    const blocked = await call("POST", "/api/accounts/test", sampleInput());
    expect(blocked.statusCode).toBe(429);
    expect(blocked.json().error).toBe("muitos_testes");
    expect(Number(blocked.headers["retry-after"])).toBeGreaterThan(0);

    const other = await app.inject({ method: "POST", url: "/api/login", payload: { username: "admin", password: PASSWORD } });
    const res = await app.inject({
      method: "POST",
      url: "/api/accounts/test",
      payload: sampleInput(),
      cookies: { [SESSION_COOKIE]: other.cookies.find((c) => c.name === SESSION_COOKIE)!.value },
      headers: { [CSRF_HEADER]: other.json().csrfToken },
    });
    expect(res.statusCode).toBe(429);
  });
});

describe("teto de conexões simultâneas", () => {
  it("recusa com 429 quando o usuário já tem conexões demais abertas", async () => {
    const db = openDatabase(":memory:");
    const config = loadConfig({ MANDAI_SECRET: "s".repeat(40), MANDAI_CLIENT_DIR: "/nao/existe" });
    const auth = new AuthService(db, config.sessionTtlHours);
    await auth.ensureInitialAdmin("admin", PASSWORD);
    let unblock: (v: string[]) => void = () => undefined;
    const pending = new Promise<string[]>((resolve) => {
      unblock = resolve;
    });
    const app = await buildApp({
      config,
      db,
      auth,
      mail: { resolver: () => pending },
      mailLimits: { perUser: 1 },
    });
    try {
      const login = await app.inject({ method: "POST", url: "/api/login", payload: { username: "admin", password: PASSWORD } });
      const cookies = { [SESSION_COOKIE]: login.cookies.find((c) => c.name === SESSION_COOKIE)!.value };
      const headers = { [CSRF_HEADER]: login.json().csrfToken };
      const id = (await app.inject({ method: "POST", url: "/api/accounts", payload: sampleInput(), cookies, headers })).json()
        .account.id;

      const first = app.inject({ method: "GET", url: `/api/accounts/${id}/folders`, cookies });
      await new Promise((r) => setTimeout(r, 20));
      const second = await app.inject({ method: "GET", url: `/api/accounts/${id}/messages`, cookies });
      expect(second.statusCode).toBe(429);
      expect(second.json().error).toBe("muitas_conexoes");

      unblock(["10.0.0.1"]);
      expect((await first).json().error).toBe("host_nao_permitido");
      // Liberou a vaga.
      expect((await app.inject({ method: "GET", url: `/api/accounts/${id}/folders`, cookies })).statusCode).toBe(502);
    } finally {
      await app.close();
      db.close();
    }
  });

  it("MANDAI_EXTRA_MAIL_PORTS libera portas extras e é validado", () => {
    expect(loadConfig({ MANDAI_SECRET: "s".repeat(40), MANDAI_EXTRA_MAIL_PORTS: "3143, 3025" }).extraMailPorts).toEqual([
      3143, 3025,
    ]);
    expect(() => loadConfig({ MANDAI_SECRET: "s".repeat(40), MANDAI_EXTRA_MAIL_PORTS: "abc" })).toThrow();
  });
});
