import type { FastifyInstance } from "fastify";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { createServer, type Server, type Socket } from "node:net";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { buildApp, CSRF_HEADER, SESSION_COOKIE } from "../src/app.js";
import { AuthService } from "../src/auth.js";
import { loadConfig } from "../src/config.js";
import { SecretBox } from "../src/crypto.js";
import { openDatabase, type Db } from "../src/db.js";
import { AccountStore, type AccountInput, type MailAccountSecret } from "../src/mail/accounts.js";
import { testConnection, type MailOptions } from "../src/mail/client.js";

const PASSWORD = "senha-forte-123";

/** Servidor TCP que aceita a conexão e nunca responde (como o SMTP da KingHost bloqueado para o IP). */
async function listenMute(): Promise<{ port: number; close: () => Promise<void> }> {
  const sockets = new Set<Socket>();
  const server: Server = createServer((s) => {
    sockets.add(s);
    s.on("error", () => undefined);
    s.on("close", () => sockets.delete(s));
  });
  await new Promise<void>((r) => server.listen(0, "127.0.0.1", r));
  const port = (server.address() as { port: number }).port;
  return {
    port,
    close: () =>
      new Promise<void>((r) => {
        for (const s of sockets) s.destroy();
        server.close(() => r());
      }),
  };
}

/** IMAP mínimo que aceita qualquer login. */
async function listenFakeImap(): Promise<{ port: number; close: () => Promise<void> }> {
  const sockets = new Set<Socket>();
  const server = createServer((s) => {
    sockets.add(s);
    s.on("error", () => undefined);
    s.on("close", () => sockets.delete(s));
    s.write("* OK IMAP4rev1 pronto\r\n");
    let buf = "";
    s.on("data", (d) => {
      buf += d.toString("latin1");
      let i: number;
      while ((i = buf.indexOf("\r\n")) >= 0) {
        const line = buf.slice(0, i);
        buf = buf.slice(i + 2);
        const [tag, cmd] = line.split(" ");
        if (cmd?.toUpperCase() === "CAPABILITY") s.write(`* CAPABILITY IMAP4rev1 AUTH=PLAIN\r\n${tag} OK ok\r\n`);
        else if (cmd?.toUpperCase() === "LOGOUT") s.write(`* BYE\r\n${tag} OK tchau\r\n`);
        else s.write(`${tag} OK ok\r\n`);
      }
    });
  });
  await new Promise<void>((r) => server.listen(0, "127.0.0.1", r));
  const port = (server.address() as { port: number }).port;
  return {
    port,
    close: () =>
      new Promise<void>((r) => {
        for (const s of sockets) s.destroy();
        server.close(() => r());
      }),
  };
}

const opts = (over: Partial<MailOptions> = {}): MailOptions => ({
  allowPrivateHosts: true,
  resolver: async () => ["127.0.0.1"],
  connectionTimeoutMs: 400,
  socketTimeoutMs: 400,
  logoutTimeoutMs: 200,
  testTimeoutMs: 20_000,
  ...over,
});

const account = (imapPort: number, smtpPort: number, smtpSecurity: "tls" | "none" = "none"): MailAccountSecret => ({
  id: 0,
  label: "KingHost",
  email: "ana@exemplo.com.br",
  username: "ana@exemplo.com.br",
  password: "segredo",
  readOnly: false,
  imap: { host: "imap.kinghost.net", port: imapPort, security: "none" },
  smtp: { host: "smtp.kinghost.net", port: smtpPort, security: smtpSecurity },
});

describe("teste de conexão com SMTP que não responde", () => {
  it("IMAP ok + SMTP mudo: devolve cada resultado separado, com host:porta e 'tempo esgotado'", async () => {
    const imap = await listenFakeImap();
    const mute = await listenMute();
    try {
      const started = Date.now();
      const r = await testConnection(account(imap.port, mute.port), opts());
      expect(r.imap).toEqual({ ok: true });
      expect(r.smtp).toMatchObject({ ok: false, code: "tempo_esgotado" });
      expect(r.smtp.ok === false && r.smtp.message).toBe(`não conectou em smtp.kinghost.net:${mute.port} (tempo esgotado)`);
      expect(Date.now() - started).toBeLessThan(5000);
    } finally {
      await imap.close();
      await mute.close();
    }
  });

  it("prazo total corta o teste mesmo se o timeout de conexão for enorme", async () => {
    const mute = await listenMute();
    const imap = await listenFakeImap();
    try {
      const started = Date.now();
      const r = await testConnection(
        account(imap.port, mute.port),
        opts({ connectionTimeoutMs: 60_000, socketTimeoutMs: 60_000, testTimeoutMs: 600 }),
      );
      expect(Date.now() - started).toBeLessThan(3000);
      expect(r.imap.ok).toBe(true);
      expect(r.smtp).toMatchObject({ ok: false, code: "tempo_esgotado" });
    } finally {
      await imap.close();
      await mute.close();
    }
  });

  it("IMAP mudo também não trava e é relatado como Recebimento com host:porta", async () => {
    const mute = await listenMute();
    try {
      const r = await testConnection(account(mute.port, mute.port), opts({ testTimeoutMs: 600 }));
      expect(r.imap).toMatchObject({ ok: false, code: "tempo_esgotado" });
      expect(r.imap.ok === false && r.imap.message).toBe(`não conectou em imap.kinghost.net:${mute.port} (tempo esgotado)`);
    } finally {
      await mute.close();
    }
  });
});

describe("conta somente leitura", () => {
  let db: Db;
  let app: FastifyInstance;
  let cookie: string;
  let csrf: string;
  beforeEach(async () => {
    db = openDatabase(":memory:");
    const config = loadConfig({ MANDAI_SECRET: "s".repeat(40), MANDAI_CLIENT_DIR: "/nao/existe" });
    const auth = new AuthService(db, config.sessionTtlHours);
    await auth.ensureInitialAdmin("admin", PASSWORD);
    app = await buildApp({ config, db, auth, mail: { resolver: async () => ["10.0.0.9"], connectionTimeoutMs: 2000, socketTimeoutMs: 2000 } });
    const res = await app.inject({ method: "POST", url: "/api/login", payload: { username: "admin", password: PASSWORD } });
    cookie = res.cookies.find((c) => c.name === SESSION_COOKIE)!.value;
    csrf = res.json().csrfToken;
  });
  afterEach(async () => {
    await app.close();
    db.close();
  });
  const call = (method: "GET" | "POST" | "PUT", url: string, payload?: unknown) =>
    app.inject({ method, url, payload: payload as object | undefined, cookies: { [SESSION_COOKIE]: cookie }, headers: { [CSRF_HEADER]: csrf } });
  const body = (over: Record<string, unknown> = {}) => ({
    email: "ana@exemplo.com.br",
    password: "segredo",
    imap: { host: "imap.exemplo.com.br", port: 993, security: "tls" },
    smtp: { host: "smtp.exemplo.com.br", port: 465, security: "tls" },
    ...over,
  });

  it("salva como somente leitura quando pedido, e contas normais continuam com readOnly=false", async () => {
    const ro = await call("POST", "/api/accounts", body({ readOnly: true }));
    expect(ro.statusCode).toBe(201);
    expect(ro.json().account.readOnly).toBe(true);
    const normal = await call("POST", "/api/accounts", body());
    expect(normal.json().account.readOnly).toBe(false);
    const list = (await call("GET", "/api/accounts")).json().accounts;
    expect(list.map((a: { readOnly: boolean }) => a.readOnly)).toEqual([true, false]);
  });

  it("editar os servidores sem readOnly volta a conta para envio habilitado", async () => {
    const id = (await call("POST", "/api/accounts", body({ readOnly: true }))).json().account.id;
    const res = await call("PUT", `/api/accounts/${id}`, body({ password: "" }));
    expect(res.statusCode).toBe(200);
    expect(res.json().account.readOnly).toBe(false);
  });

  it("envio por conta somente leitura é recusado com 409 e mensagem clara, sem tentar conexão", async () => {
    const id = (await call("POST", "/api/accounts", body({ readOnly: true }))).json().account.id;
    const res = await call("POST", `/api/accounts/${id}/send`, { to: ["x@exemplo.com"], subject: "oi", text: "oi" });
    expect(res.statusCode).toBe(409);
    expect(res.json().error).toBe("conta_somente_leitura");
    expect(res.json().message).toContain("envio não está disponível");
  });

  it("conta já existente (antes da migração) continua com envio habilitado", () => {
    const store = new AccountStore(db, new SecretBox("s".repeat(40), "k1"));
    const input: AccountInput = {
      label: "A", email: "a@exemplo.com", username: "a@exemplo.com", password: "x",
      imap: { host: "imap.exemplo.com", port: 993, security: "tls" },
      smtp: { host: "smtp.exemplo.com", port: 465, security: "tls" },
    };
    expect(store.create(1, input).readOnly).toBe(false);
  });
});

describe("migração", () => {
  it("banco anterior à W10 (user_version 4) com contas migra sem perder nada e a conta segue com envio habilitado", async () => {
    const dir = mkdtempSync(join(tmpdir(), "mandai-mig-"));
    try {
      const first = openDatabase(dir);
      const box = new SecretBox("s".repeat(40), "k1");
      first.prepare("INSERT INTO users (username, password_hash, created_at) VALUES ('u', 'x', 1)").run();
      const store = new AccountStore(first, box);
      const created = store.create(1, {
        label: "Antiga", email: "a@exemplo.com", username: "a@exemplo.com", password: "x",
        imap: { host: "imap.exemplo.com", port: 993, security: "tls" },
        smtp: { host: "smtp.exemplo.com", port: 465, security: "tls" },
      });
      // Volta ao estado da W7: sem a tabela da W10.
      first.exec("DROP TABLE mail_account_readonly");
      first.pragma("user_version = 4");
      first.close();

      const migrated = openDatabase(dir);
      expect(migrated.pragma("user_version", { simple: true })).toBe(5);
      const again = new AccountStore(migrated, box).get(1, created.id);
      expect(again).toMatchObject({ label: "Antiga", readOnly: false });
      migrated.close();
    } finally {
      rmSync(dir, { recursive: true, force: true });
    }
  });
});
