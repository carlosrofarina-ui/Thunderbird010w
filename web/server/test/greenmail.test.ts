import type { FastifyInstance } from "fastify";
import { ImapFlow } from "imapflow";
import nodemailer from "nodemailer";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { buildApp, CSRF_HEADER, SESSION_COOKIE } from "../src/app.js";
import { AuthService } from "../src/auth.js";
import { loadConfig } from "../src/config.js";
import { openDatabase, type Db } from "../src/db.js";
import { DEFAULT_TIMEOUTS, listMessages, withImap } from "../src/mail/client.js";

/**
 * Integração com o GreenMail (servidor IMAP/SMTP falso, com autenticação ligada). Roda no CI, onde
 * GREENMAIL_HOST está definido. Localmente:
 *   java -Dgreenmail.setup.test.all -Dgreenmail.users=vitest:senha-vitest@exemplo.com.br,e2e:senha-e2e@exemplo.com.br,leitura:senha-leitura@exemplo.com.br \
 *        -Dgreenmail.users.login=email -jar greenmail-standalone.jar
 *   GREENMAIL_HOST=127.0.0.1 npm test
 */
const HOST = process.env.GREENMAIL_HOST;
const IMAP_PORT = Number(process.env.GREENMAIL_IMAP_PORT ?? 3143);
const SMTP_PORT = Number(process.env.GREENMAIL_SMTP_PORT ?? 3025);
const USER = "vitest@exemplo.com.br";
const USER_PASSWORD = "senha-vitest";
const PASSWORD = "senha-forte-123";

describe.skipIf(!HOST)("integração com GreenMail", () => {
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

  const accountBody = (overrides: { imapPort?: number; password?: string } = {}) => ({
    label: "GreenMail",
    email: USER,
    username: USER,
    password: overrides.password ?? USER_PASSWORD,
    imap: { host: HOST, port: overrides.imapPort ?? IMAP_PORT, security: "none" },
    smtp: { host: HOST, port: SMTP_PORT, security: "none" },
  });

  const subjects = (page: { messages: { subject: string }[] }) => page.messages.map((m) => m.subject);

  beforeAll(async () => {
    // Esvazia a caixa (o GreenMail local pode ter sobras de outra execução).
    const imap = new ImapFlow({
      host: HOST,
      port: IMAP_PORT,
      secure: false,
      doSTARTTLS: false,
      auth: { user: USER, pass: USER_PASSWORD },
      logger: false,
    });
    await imap.connect();
    const lock = await imap.getMailboxLock("INBOX");
    try {
      if (imap.mailbox && imap.mailbox.exists > 0) await imap.messageDelete("1:*");
    } finally {
      lock.release();
    }
    await imap.logout();

    const transport = nodemailer.createTransport({
      host: HOST,
      port: SMTP_PORT,
      secure: false,
      ignoreTLS: true,
      auth: { user: USER, pass: USER_PASSWORD },
    });
    const list = ["Reunião amanhã — pauta de ação", "Relatório mensal", "Promoção imperdível", "Atenção: boleto"];
    for (const [i, subject] of list.entries()) {
      await transport.sendMail({
        from: i === 2 ? "Loja <no-reply@loja.com.br>" : "João Gonçalves <joao@exemplo.com.br>",
        to: USER,
        subject,
        text: `Olá! Mensagem ${i} com acentuação: café, pão, ação.`,
        attachments: i === 3 ? [{ filename: "boleto.pdf", content: Buffer.from("%PDF-1.4 teste") }] : undefined,
        date: new Date(Date.UTC(2026, 10, 10 + i, 12)),
      });
    }
    // Assunto em ISO-8859-1 codificado (encoded-word), como mandam clientes antigos.
    await transport.sendMail({
      envelope: { from: "antigo@exemplo.com.br", to: [USER] },
      raw: [
        "From: =?ISO-8859-1?Q?Jos=E9_Concei=E7=E3o?= <antigo@exemplo.com.br>",
        `To: ${USER}`,
        "Subject: =?ISO-8859-1?Q?Cota=E7=E3o_de_pre=E7os?=",
        "Date: Sat, 15 Nov 2026 12:00:00 +0000",
        "MIME-Version: 1.0",
        "Content-Type: text/plain; charset=ISO-8859-1",
        "Content-Transfer-Encoding: quoted-printable",
        "",
        "Ol=E1, segue a cota=E7=E3o.",
        "",
      ].join("\r\n"),
    });
    transport.close();

    db = openDatabase(":memory:");
    const config = loadConfig({
      MANDAI_SECRET: "s".repeat(40),
      MANDAI_CLIENT_DIR: "/nao/existe",
      MANDAI_ALLOW_PRIVATE_MAIL_HOSTS: "true",
      MANDAI_ALLOW_INSECURE_MAIL: "true",
      MANDAI_EXTRA_MAIL_PORTS: `${IMAP_PORT},${SMTP_PORT},1`,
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

  it("senha errada vira 'autenticacao' no IMAP e no SMTP, sem ecoar a senha", async () => {
    const res = await call("POST", "/api/accounts/test", accountBody({ password: "senha-errada-xyz" }));
    const body = res.json();
    expect(body.ok).toBe(false);
    expect(body.imap.code).toBe("autenticacao");
    expect(body.smtp.code).toBe("autenticacao");
    expect(res.body).not.toContain("senha-errada-xyz");
  });

  it("porta errada dá erro claro", async () => {
    const body = (await call("POST", "/api/accounts/test", accountBody({ imapPort: 1 }))).json();
    expect(body.ok).toBe(false);
    expect(body.imap.code).toBe("conexao_recusada");
  });

  it("salva a conta e lista as pastas", async () => {
    const created = await call("POST", "/api/accounts", accountBody());
    expect(created.statusCode).toBe(201);
    accountId = created.json().account.id;
    const res = await call("GET", `/api/accounts/${accountId}/folders`);
    expect(res.statusCode).toBe(200);
    const inbox = res.json().folders.find((f: { path: string }) => f.path === "INBOX");
    expect(inbox).toMatchObject({ name: "Caixa de entrada", specialUse: "\\Inbox", unseen: 5 });
  });

  it("pagina por cursor de UID, mais novas primeiro, com acentos e anexo", async () => {
    const first = (await call("GET", `/api/accounts/${accountId}/messages?folder=INBOX&pageSize=3`)).json();
    expect(first.total).toBe(5);
    expect(first.uidValidity).toMatch(/^\d+$/);
    expect(subjects(first)).toEqual(["Cotação de preços", "Atenção: boleto", "Promoção imperdível"]);
    expect(first.messages[0].from).toEqual({ name: "José Conceição", address: "antigo@exemplo.com.br" });
    expect(first.messages[1]).toMatchObject({ hasAttachments: true, seen: false });
    expect(first.nextBefore).toBe(first.messages[2].uid);

    const second = (
      await call(
        "GET",
        `/api/accounts/${accountId}/messages?folder=INBOX&pageSize=3&before=${first.nextBefore}&uidValidity=${first.uidValidity}`,
      )
    ).json();
    expect(subjects(second)).toEqual(["Relatório mensal", "Reunião amanhã — pauta de ação"]);
    expect(second.nextBefore).toBeNull();
    expect(second.messages[1].from).toEqual({ name: "João Gonçalves", address: "joao@exemplo.com.br" });
  });

  it("cursor no início devolve lista vazia com o total certo (com e sem busca)", async () => {
    const plain = (await call("GET", `/api/accounts/${accountId}/messages?before=1`)).json();
    expect(plain).toMatchObject({ total: 5, nextBefore: null, messages: [] });
    const search = (await call("GET", `/api/accounts/${accountId}/messages?before=1&q=joao@exemplo.com.br`)).json();
    expect(search).toMatchObject({ total: 3, nextBefore: null, messages: [] });
  });

  it("sem ESEARCH, a paginação por busca binária dá o mesmo resultado", async () => {
    const imapAccount = { username: USER, password: USER_PASSWORD, imap: { host: HOST!, port: IMAP_PORT, security: "none" as const } };
    const opts = { allowPrivateHosts: true, resolver: async () => [HOST!], ...DEFAULT_TIMEOUTS };
    const pages: string[][] = [];
    let before: number | undefined;
    do {
      const page = await withImap(imapAccount, opts, (client) =>
        listMessages(client, { folder: "INBOX", pageSize: 2, query: "", before, forceBinarySearch: true }),
      );
      pages.push(subjects(page));
      before = page.nextBefore ?? undefined;
    } while (before !== undefined);
    expect(pages).toEqual([
      ["Cotação de preços", "Atenção: boleto"],
      ["Promoção imperdível", "Relatório mensal"],
      ["Reunião amanhã — pauta de ação"],
    ]);
  });

  it("UIDVALIDITY diferente devolve 409 (pasta mudou)", async () => {
    const res = await call("GET", `/api/accounts/${accountId}/messages?before=99&uidValidity=1`);
    expect(res.statusCode).toBe(409);
    expect(res.json().error).toBe("pasta_mudou");
  });

  it("busca por assunto e por remetente", async () => {
    const bySubject = (await call("GET", `/api/accounts/${accountId}/messages?q=${encodeURIComponent("Relatório")}`)).json();
    expect(subjects(bySubject)).toEqual(["Relatório mensal"]);
    expect(bySubject.truncated).toBe(false);
    // O GreenMail só casa FROM com o endereço inteiro; servidores reais (RFC 3501) aceitam trecho.
    const byFrom = (await call("GET", `/api/accounts/${accountId}/messages?q=no-reply@loja.com.br`)).json();
    expect(byFrom.total).toBe(1);
    expect(byFrom.messages[0].subject).toBe("Promoção imperdível");
  });

  it("busca com resultados demais considera só os mais recentes e avisa", async () => {
    // GreenMail casa FROM só com endereço inteiro: usa o remetente que aparece em 3 mensagens.
    const byAddress = await withImap(
      { username: USER, password: USER_PASSWORD, imap: { host: HOST!, port: IMAP_PORT, security: "none" } },
      { allowPrivateHosts: true, resolver: async () => [HOST!], ...DEFAULT_TIMEOUTS },
      (client) =>
        listMessages(client, { folder: "INBOX", pageSize: 10, query: "joao@exemplo.com.br", maxSearchResults: 2 }),
    );
    expect(byAddress.truncated).toBe(true);
    expect(byAddress.total).toBe(2);
    expect(subjects(byAddress)).toEqual(["Atenção: boleto", "Relatório mensal"]);
  });
});
