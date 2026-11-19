import type { FastifyInstance } from "fastify";
import { ImapFlow } from "imapflow";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { buildApp, CSRF_HEADER, SESSION_COOKIE } from "../src/app.js";
import { AuthService } from "../src/auth.js";
import { loadConfig } from "../src/config.js";
import { openDatabase, type Db } from "../src/db.js";

/**
 * Leitura (W4) contra o GreenMail, com um usuário só dela ("leitura") para não disputar a caixa com os
 * outros testes, que rodam em paralelo. As mensagens entram por APPEND (cru, com charset/anexos sob controle).
 */
const HOST = process.env.GREENMAIL_HOST;
const IMAP_PORT = Number(process.env.GREENMAIL_IMAP_PORT ?? 3143);
const SMTP_PORT = Number(process.env.GREENMAIL_SMTP_PORT ?? 3025);
const USER = "leitura@exemplo.com.br";
const USER_PASSWORD = "senha-leitura";
const PASSWORD = "senha-forte-123";

const PIXEL = "R0lGODlhAQABAIAAAP///wAAACH5BAEAAAAALAAAAAABAAEAAAICRAEAOw==";

function htmlWithAttachment(): string {
  return [
    "From: =?UTF-8?Q?Jo=C3=A3o_Gon=C3=A7alves?= <joao@exemplo.com.br>",
    `To: ${USER}`,
    "Cc: Maria <maria@exemplo.com.br>",
    "Subject: =?UTF-8?Q?Relat=C3=B3rio_com_anexo?=",
    "Date: Mon, 17 Nov 2026 10:00:00 +0000",
    "MIME-Version: 1.0",
    'Content-Type: multipart/mixed; boundary="mix"',
    "",
    "--mix",
    'Content-Type: multipart/related; boundary="rel"',
    "",
    "--rel",
    'Content-Type: multipart/alternative; boundary="alt"',
    "",
    "--alt",
    "Content-Type: text/plain; charset=utf-8",
    "Content-Transfer-Encoding: 8bit",
    "",
    "Olá! Segue o relatório de ação.",
    "--alt",
    "Content-Type: text/html; charset=utf-8",
    "Content-Transfer-Encoding: 8bit",
    "",
    '<p onclick="x()">Olá! Segue o <b>relatório</b> de ação.</p><script>alert(1)</script>' +
      '<img src="cid:logo@mandai"><img src="https://rastreio.example/p.gif" width="1" height="1">',
    "--alt--",
    "--rel",
    "Content-Type: image/gif",
    "Content-ID: <logo@mandai>",
    "Content-Disposition: inline",
    "Content-Transfer-Encoding: base64",
    "",
    PIXEL,
    "--rel--",
    "--mix",
    'Content-Type: application/pdf; name="relatório.pdf"',
    "Content-Disposition: attachment; filename*=UTF-8''relat%C3%B3rio.pdf",
    "Content-Transfer-Encoding: base64",
    "",
    Buffer.from("%PDF-1.4 conteúdo de teste").toString("base64"),
    "--mix--",
    "",
  ].join("\r\n");
}

function latin1NoCharset(): Buffer {
  return Buffer.concat([
    Buffer.from(
      [
        "From: antigo@exemplo.com.br",
        `To: ${USER}`,
        "Subject: Sem charset",
        "Date: Tue, 18 Nov 2026 10:00:00 +0000",
        "MIME-Version: 1.0",
        "Content-Type: text/plain",
        "Content-Transfer-Encoding: 8bit",
        "",
        "",
      ].join("\r\n"),
    ),
    Buffer.from("Cotação do preço: R$ 10\r\n", "latin1"),
  ]);
}

describe.skipIf(!HOST)("leitura de e-mail com GreenMail", () => {
  let db: Db;
  let app: FastifyInstance;
  let cookie: string;
  let csrf: string;
  let accountId: number;
  let uidValidity: string;
  let uidHtml: number;
  let uidLatin: number;
  let uidExtra: number;

  const call = (method: "GET" | "POST", url: string, payload?: unknown) =>
    app.inject({
      method,
      url,
      payload: payload as object | undefined,
      cookies: { [SESSION_COOKIE]: cookie },
      headers: { [CSRF_HEADER]: csrf },
    });

  const imap = () =>
    new ImapFlow({
      host: HOST!,
      port: IMAP_PORT,
      secure: false,
      doSTARTTLS: false,
      auth: { user: USER, pass: USER_PASSWORD },
      logger: false,
    });

  const read = (uid: number, extra = "") =>
    call("GET", `/api/accounts/${accountId}/messages/${uid}?folder=INBOX&uidValidity=${uidValidity}${extra}`);

  beforeAll(async () => {
    // Começa limpo: sem Lixeira (de uma execução anterior) e com a caixa vazia.
    const cleanup = imap();
    await cleanup.connect();
    // O GreenMail 2.1.3 derruba a conexão ao apagar uma pasta que outra sessão já abriu (NPE no servidor),
    // então a Lixeira de uma execução anterior é renomeada em vez de apagada.
    for (const f of await cleanup.list()) {
      if (f.path === "Lixeira") await cleanup.mailboxRename(f.path, `antiga-${Date.now()}`);
    }
    cleanup.close();
    const client = imap();
    await client.connect();
    const lock = await client.getMailboxLock("INBOX");
    try {
      if (client.mailbox && client.mailbox.exists > 0) await client.messageDelete("1:*");
    } finally {
      lock.release();
    }
    uidHtml = (await client.append("INBOX", htmlWithAttachment()))!.uid!;
    uidLatin = (await client.append("INBOX", latin1NoCharset()))!.uid!;
    uidExtra = (await client.append("INBOX", "Subject: Para a lixeira\r\nFrom: a@exemplo.com.br\r\n\r\nx\r\n"))!.uid!;
    const status = await client.status("INBOX", { uidValidity: true });
    uidValidity = String(status.uidValidity);
    await client.logout();

    db = openDatabase(":memory:");
    const config = loadConfig({
      MANDAI_SECRET: "s".repeat(40),
      MANDAI_CLIENT_DIR: "/nao/existe",
      MANDAI_ALLOW_PRIVATE_MAIL_HOSTS: "true",
      MANDAI_ALLOW_INSECURE_MAIL: "true",
      MANDAI_EXTRA_MAIL_PORTS: `${IMAP_PORT},${SMTP_PORT}`,
    });
    const auth = new AuthService(db, config.sessionTtlHours);
    await auth.ensureInitialAdmin("admin", PASSWORD);
    app = await buildApp({ config, db, auth, mail: { connectionTimeoutMs: 5000, socketTimeoutMs: 10_000 } });
    const res = await app.inject({ method: "POST", url: "/api/login", payload: { username: "admin", password: PASSWORD } });
    cookie = res.cookies.find((c) => c.name === SESSION_COOKIE)!.value;
    csrf = res.json().csrfToken;
    const created = await call("POST", "/api/accounts", {
      label: "Leitura",
      email: USER,
      username: USER,
      password: USER_PASSWORD,
      imap: { host: HOST, port: IMAP_PORT, security: "none" },
      smtp: { host: HOST, port: SMTP_PORT, security: "none" },
    });
    accountId = created.json().account.id;
  }, 30_000);

  afterAll(async () => {
    await app?.close();
    db?.close();
  });

  const body = (uid: number, extra = "") =>
    call("GET", `/api/accounts/${accountId}/messages/${uid}/body?folder=INBOX&uidValidity=${uidValidity}${extra}`);

  it("lê os dados sem marcar como lida; o HTML vem limpo pela rota do corpo", async () => {
    const res = await read(uidHtml);
    expect(res.statusCode).toBe(200);
    const m = res.json().message;
    expect(m.subject).toBe("Relatório com anexo");
    expect(m.from).toEqual({ name: "João Gonçalves", address: "joao@exemplo.com.br" });
    expect(m.cc).toEqual([{ name: "Maria", address: "maria@exemplo.com.br" }]);
    expect(m.date).toBe("2026-11-17T10:00:00.000Z");
    expect(m).toMatchObject({ hasHtml: true, text: "", blockedImages: 1, seen: false });
    expect(m).not.toHaveProperty("html");
    expect(m.attachments).toEqual([
      { part: expect.any(String), filename: "relatório.pdf", contentType: "application/pdf", size: expect.any(Number) },
    ]);
    // GET não altera nada: continua não lida.
    expect((await read(uidHtml)).json().message.seen).toBe(false);

    const doc = await body(uidHtml);
    expect(doc.statusCode).toBe(200);
    expect(doc.headers["content-type"]).toBe("text/html; charset=utf-8");
    expect(doc.headers["content-security-policy"]).toContain("img-src data:;");
    expect(doc.headers["content-security-policy"]).toContain("sandbox allow-popups");
    expect(doc.headers["x-frame-options"]).toBe("SAMEORIGIN");
    expect(doc.body).toContain("<b>relatório</b> de ação");
    expect(doc.body).not.toMatch(/<script|onclick|rastreio\.example/);
    expect(doc.body).toContain(`src="data:image/gif;base64,${PIXEL}"`);
  });

  it("com images=1 o corpo traz a imagem https e a CSP libera https", async () => {
    const doc = await body(uidHtml, "&images=1");
    expect(doc.body).toContain('src="https://rastreio.example/p.gif"');
    expect(doc.headers["content-security-policy"]).toContain("img-src data: https:;");
  });

  it("a CSP do painel não libera imagens externas", async () => {
    const res = await call("GET", "/api/accounts");
    expect(res.headers["content-security-policy"]).toContain("img-src 'self' data:;");
    expect(res.headers["x-frame-options"]).toBe("DENY");
  });

  it("erros do corpo saem como página emoldurável em pt-BR (não JSON, não X-Frame DENY)", async () => {
    const onlyText = await body(uidLatin);
    expect(onlyText.statusCode).toBe(404);
    expect(onlyText.headers["content-type"]).toBe("text/html; charset=utf-8");
    expect(onlyText.headers["x-frame-options"]).toBe("SAMEORIGIN");
    expect(onlyText.headers["content-security-policy"]).toContain("frame-ancestors 'self'");
    expect(onlyText.body).toContain("Este e-mail não tem conteúdo HTML.");

    const missing = await body(999_999);
    expect(missing.statusCode).toBe(404);
    expect(missing.body).toContain("Mensagem não encontrada");

    const stale = await call("GET", `/api/accounts/${accountId}/messages/${uidHtml}/body?folder=INBOX&uidValidity=1`);
    expect(stale.statusCode).toBe(409);
    expect(stale.body).toContain("A pasta mudou no servidor");
    expect(stale.headers["x-frame-options"]).toBe("SAMEORIGIN");
  });

  it("dados + corpo baixam a mensagem uma vez só (cache curto)", async () => {
    const client = imap();
    await client.connect();
    const uid = (await client.append("INBOX", `Subject: Cache\r\nFrom: c@exemplo.com.br\r\nContent-Type: text/html; charset=utf-8\r\n\r\n<p>do cache</p>\r\n`))!.uid!;
    expect((await read(uid)).statusCode).toBe(200);
    // Some do servidor depois do GET dos dados: o corpo ainda sai, sem nova conexão, porque veio do cache.
    const lock = await client.getMailboxLock("INBOX");
    try {
      await client.messageDelete(String(uid), { uid: true });
    } finally {
      lock.release();
    }
    await client.logout();
    const doc = await body(uid);
    expect(doc.statusCode).toBe(200);
    expect(doc.body).toContain("<p>do cache</p>");
    expect((await read(uid)).statusCode).toBe(404);
  });

  it("a lista esconde mensagens marcadas \\Deleted (esperando EXPUNGE)", async () => {
    const client = imap();
    await client.connect();
    const uid = (await client.append("INBOX", "Subject: Marcada para excluir\r\nFrom: d@exemplo.com.br\r\n\r\nx\r\n", ["\\Deleted"]))!
      .uid!;
    await client.logout();
    const list = (await call("GET", `/api/accounts/${accountId}/messages?folder=INBOX`)).json();
    expect(list.messages.map((m: { uid: number }) => m.uid)).not.toContain(uid);
    const search = (await call("GET", `/api/accounts/${accountId}/messages?folder=INBOX&q=d@exemplo.com.br`)).json();
    expect(search.messages).toEqual([]);
  });

  it("texto sem charset em Latin-1 aparece com acentos", async () => {
    const m = (await read(uidLatin)).json().message;
    expect(m.text.trim()).toBe("Cotação do preço: R$ 10");
    expect(m.hasHtml).toBe(false);
  });

  it("baixa o anexo como arquivo, com nome UTF-8 e sem sniffing", async () => {
    const m = (await read(uidHtml)).json().message;
    const part = m.attachments[0].part;
    const res = await call(
      "GET",
      `/api/accounts/${accountId}/messages/${uidHtml}/attachments/${part}?folder=INBOX&uidValidity=${uidValidity}`,
    );
    expect(res.statusCode).toBe(200);
    expect(res.headers["content-type"]).toBe("application/octet-stream");
    expect(res.headers["x-content-type-options"]).toBe("nosniff");
    expect(res.headers["content-disposition"]).toBe(
      "attachment; filename=\"relatorio.pdf\"; filename*=UTF-8''relat%C3%B3rio.pdf",
    );
    expect(res.rawPayload.toString()).toBe("%PDF-1.4 conteúdo de teste");
  });

  it("não baixa partes que não são anexo (ex.: o corpo HTML)", async () => {
    const res = await call(
      "GET",
      `/api/accounts/${accountId}/messages/${uidHtml}/attachments/1.1.2?folder=INBOX&uidValidity=${uidValidity}`,
    );
    expect(res.statusCode).toBe(404);
    expect(res.json().error).toBe("anexo_nao_encontrado");
  });

  it("marca e desmarca lida e estrela", async () => {
    const flags = (body: object) =>
      call("POST", `/api/accounts/${accountId}/messages/${uidLatin}/flags`, { folder: "INBOX", uidValidity, ...body });
    expect((await flags({ seen: false, flagged: true })).statusCode).toBe(200);
    let list = (await call("GET", `/api/accounts/${accountId}/messages?folder=INBOX`)).json();
    expect(list.messages.find((x: { uid: number }) => x.uid === uidLatin)).toMatchObject({ seen: false, flagged: true });
    expect((await flags({ flagged: false })).statusCode).toBe(200);
    list = (await call("GET", `/api/accounts/${accountId}/messages?folder=INBOX`)).json();
    expect(list.messages.find((x: { uid: number }) => x.uid === uidLatin)).toMatchObject({ seen: false, flagged: false });
    expect((await flags({ seen: "sim" })).statusCode).toBe(400);
  });

  it("UIDVALIDITY errado devolve 409 e UID inexistente devolve 404", async () => {
    const stale = await call("GET", `/api/accounts/${accountId}/messages/${uidHtml}?folder=INBOX&uidValidity=1`);
    expect(stale.statusCode).toBe(409);
    const missing = await read(999_999);
    expect(missing.statusCode).toBe(404);
    expect(missing.json().error).toBe("mensagem_nao_encontrada");
  });

  it("sem Lixeira, excluir pede confirmação e depois exclui de vez", async () => {
    const del = (body: object) =>
      call("POST", `/api/accounts/${accountId}/messages/${uidLatin}/delete`, { folder: "INBOX", uidValidity, ...body });
    const ask = await del({});
    expect(ask.statusCode).toBe(409);
    expect(ask.json().error).toBe("confirmar_exclusao");
    const done = await del({ permanent: true });
    expect(done.statusCode).toBe(200);
    expect(done.json()).toEqual({ result: "excluida" });
    expect((await read(uidLatin)).statusCode).toBe(404);
  });

  it("com Lixeira, excluir move para ela", async () => {
    const client = imap();
    await client.connect();
    await client.mailboxCreate("Lixeira");
    await client.logout();
    const res = await call("POST", `/api/accounts/${accountId}/messages/${uidExtra}/delete`, { folder: "INBOX", uidValidity });
    expect(res.statusCode).toBe(200);
    expect(res.json()).toEqual({ result: "movida", trash: "Lixeira" });
    const trash = (await call("GET", `/api/accounts/${accountId}/messages?folder=Lixeira`)).json();
    expect(trash.messages.map((x: { subject: string }) => x.subject)).toEqual(["Para a lixeira"]);
  });
});
