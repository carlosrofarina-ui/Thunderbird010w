import type { FastifyInstance } from "fastify";
import nodemailer from "nodemailer";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { buildApp, CSRF_HEADER, SESSION_COOKIE } from "../src/app.js";
import { AuthService } from "../src/auth.js";
import { loadConfig } from "../src/config.js";
import { openDatabase, type Db } from "../src/db.js";

/**
 * Integração com o GreenMail (servidor IMAP/SMTP falso). Roda no CI, onde GREENMAIL_HOST está definido.
 * Localmente: java -Dgreenmail.setup.test.all -Dgreenmail.auth.disabled -jar greenmail-standalone.jar
 * e GREENMAIL_HOST=127.0.0.1 npm test.
 */
const HOST = process.env.GREENMAIL_HOST;
const IMAP_PORT = Number(process.env.GREENMAIL_IMAP_PORT ?? 3143);
const SMTP_PORT = Number(process.env.GREENMAIL_SMTP_PORT ?? 3025);
const PASSWORD = "senha-forte-123";

describe.skipIf(!HOST)("integração com GreenMail", () => {
  const mailbox = `w3-${Date.now()}@exemplo.com.br`;
  let db: Db;
  let app: FastifyInstance;
  let cookie: string;
  let csrf: string;
  let accountId: number;

  const call = (method: "GET" | "POST", url: string, payload?: unknown) =>
    app.inject({
      method,
      url,
      payload: payload as object | undefined,
      cookies: { [SESSION_COOKIE]: cookie },
      headers: { [CSRF_HEADER]: csrf },
    });

  const accountBody = (imapPort = IMAP_PORT) => ({
    label: "GreenMail",
    email: mailbox,
    username: mailbox,
    password: "qualquer-senha",
    imap: { host: HOST, port: imapPort, security: "none" },
    smtp: { host: HOST, port: SMTP_PORT, security: "none" },
  });

  beforeAll(async () => {
    const transport = nodemailer.createTransport({ host: HOST, port: SMTP_PORT, secure: false, ignoreTLS: true });
    const subjects = ["Reunião amanhã — pauta de ação", "Relatório mensal", "Promoção imperdível", "Atenção: boleto"];
    for (const [i, subject] of subjects.entries()) {
      await transport.sendMail({
        from: i === 2 ? "Loja <no-reply@loja.com.br>" : "João Gonçalves <joao@exemplo.com.br>",
        to: mailbox,
        subject,
        text: `Olá! Mensagem ${i} com acentuação: café, pão, ação.`,
        attachments: i === 3 ? [{ filename: "boleto.pdf", content: Buffer.from("%PDF-1.4 teste") }] : undefined,
        date: new Date(Date.UTC(2026, 10, 10 + i, 12)),
      });
    }
    transport.close();

    db = openDatabase(":memory:");
    const config = loadConfig({
      MANDAI_SECRET: "s".repeat(40),
      MANDAI_CLIENT_DIR: "/nao/existe",
      MANDAI_ALLOW_PRIVATE_MAIL_HOSTS: "true",
    });
    const auth = new AuthService(db, config.sessionTtlHours);
    await auth.ensureInitialAdmin("admin", PASSWORD);
    app = await buildApp({ config, db, auth, mail: { connectionTimeoutMs: 5000, socketTimeoutMs: 10_000 } });
    const res = await app.inject({ method: "POST", url: "/api/login", payload: { username: "admin", password: PASSWORD } });
    cookie = res.cookies.find((c) => c.name === SESSION_COOKIE)!.value;
    csrf = res.json().csrfToken;
  }, 30_000);

  afterAll(async () => {
    await app?.close();
    db?.close();
  });

  it("testa a conexão IMAP e SMTP", async () => {
    const res = await call("POST", "/api/accounts/test", accountBody());
    expect(res.json()).toMatchObject({ ok: true, imap: { ok: true }, smtp: { ok: true } });
  });

  it("porta errada dá erro claro sem expor a senha", async () => {
    const res = await call("POST", "/api/accounts/test", accountBody(1));
    const body = res.json();
    expect(body.ok).toBe(false);
    expect(body.imap.code).toBe("conexao_recusada");
    expect(res.body).not.toContain("qualquer-senha");
  });

  it("salva a conta e lista as pastas", async () => {
    const created = await call("POST", "/api/accounts", accountBody());
    expect(created.statusCode).toBe(201);
    accountId = created.json().account.id;
    const res = await call("GET", `/api/accounts/${accountId}/folders`);
    expect(res.statusCode).toBe(200);
    const inbox = res.json().folders.find((f: { path: string }) => f.path === "INBOX");
    expect(inbox).toMatchObject({ name: "Caixa de entrada", specialUse: "\\Inbox", unseen: 4 });
  });

  it("lista as mensagens mais novas primeiro, com acentos e anexo", async () => {
    const res = await call("GET", `/api/accounts/${accountId}/messages?folder=INBOX&pageSize=3`);
    expect(res.statusCode).toBe(200);
    const page = res.json();
    expect(page.total).toBe(4);
    expect(page.messages).toHaveLength(3);
    expect(page.messages[0]).toMatchObject({ subject: "Atenção: boleto", hasAttachments: true, seen: false });
    expect(page.messages[0].from).toEqual({ name: "João Gonçalves", address: "joao@exemplo.com.br" });
    expect(page.messages.map((m: { subject: string }) => m.subject)).not.toContain("Reunião amanhã — pauta de ação");

    const next = (await call("GET", `/api/accounts/${accountId}/messages?folder=INBOX&pageSize=3&page=1`)).json();
    expect(next.messages.map((m: { subject: string }) => m.subject)).toEqual(["Reunião amanhã — pauta de ação"]);
    expect(next.messages[0].hasAttachments).toBe(false);
  });

  it("busca por assunto e por remetente", async () => {
    const bySubject = (await call("GET", `/api/accounts/${accountId}/messages?q=${encodeURIComponent("Relatório")}`)).json();
    expect(bySubject.messages.map((m: { subject: string }) => m.subject)).toEqual(["Relatório mensal"]);
    // O GreenMail só casa FROM com o endereço inteiro; servidores reais (RFC 3501) aceitam trecho.
    const byFrom = (await call("GET", `/api/accounts/${accountId}/messages?q=no-reply@loja.com.br`)).json();
    expect(byFrom.total).toBe(1);
    expect(byFrom.messages[0].subject).toBe("Promoção imperdível");
  });
});
