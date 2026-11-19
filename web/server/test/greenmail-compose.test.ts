import type { FastifyInstance } from "fastify";
import { ImapFlow } from "imapflow";
import { simpleParser } from "mailparser";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { buildApp, CSRF_HEADER, SESSION_COOKIE } from "../src/app.js";
import { AuthService } from "../src/auth.js";
import { loadConfig } from "../src/config.js";
import { UploadStore } from "../src/mail/uploads.js";
import { buildMessage, buildMailOptions, removeDraft, saveDraft } from "../src/mail/compose.js";
import { openDatabase, type Db } from "../src/db.js";

/**
 * Escrita e envio (W5) contra o GreenMail: "envio" escreve, "destino" recebe. Usuários próprios para não
 * disputar caixas com os outros testes, que rodam em paralelo.
 */
const HOST = process.env.GREENMAIL_HOST;
const IMAP_PORT = Number(process.env.GREENMAIL_IMAP_PORT ?? 3143);
const SMTP_PORT = Number(process.env.GREENMAIL_SMTP_PORT ?? 3025);
const SENDER = "envio@exemplo.com.br";
const SENDER_PASSWORD = "senha-envio";
const RECIPIENT = "destino@exemplo.com.br";
const RECIPIENT_PASSWORD = "senha-destino";
const PASSWORD = "senha-forte-123";

const imap = (user: string, pass: string) =>
  new ImapFlow({ host: HOST!, port: IMAP_PORT, secure: false, doSTARTTLS: false, auth: { user, pass }, logger: false });

async function emptyMailbox(user: string, pass: string, folders: string[]) {
  const client = imap(user, pass);
  await client.connect();
  try {
    const existing = new Set((await client.list()).map((f) => f.path));
    for (const folder of folders) {
      if (!existing.has(folder)) continue;
      const lock = await client.getMailboxLock(folder);
      try {
        if (client.mailbox && client.mailbox.exists > 0) await client.messageDelete("1:*");
      } finally {
        lock.release();
      }
    }
  } finally {
    await client.logout();
  }
}

/** Mensagens de uma pasta (cruas, já analisadas). */
async function fetchAll(user: string, pass: string, folder: string) {
  const client = imap(user, pass);
  await client.connect();
  try {
    if (!(await client.list()).some((f) => f.path === folder)) return [];
    const lock = await client.getMailboxLock(folder, { readOnly: true });
    try {
      if (!client.mailbox || client.mailbox.exists === 0) return [];
      const msgs = await client.fetchAll("1:*", { uid: true, source: true, flags: true });
      return Promise.all(msgs.map(async (m) => ({ uid: m.uid, flags: m.flags, mail: await simpleParser(m.source!) })));
    } finally {
      lock.release();
    }
  } finally {
    await client.logout();
  }
}

async function waitFor<T>(fn: () => Promise<T[]>, count: number): Promise<T[]> {
  for (let i = 0; i < 40; i++) {
    const r = await fn();
    if (r.length >= count) return r;
    await new Promise((res) => setTimeout(res, 100));
  }
  return fn();
}

describe.skipIf(!HOST)("escrita e envio com GreenMail", () => {
  let db: Db;
  let app: FastifyInstance;
  let cookie: string;
  let csrf: string;
  let accountId: number;
  let originalUid: number;
  let inboxValidity: string;

  const call = (method: "GET" | "POST", url: string, payload?: unknown) =>
    app.inject({ method, url, payload: payload as object | undefined, cookies: { [SESSION_COOKIE]: cookie }, headers: { [CSRF_HEADER]: csrf } });

  beforeAll(async () => {
    await emptyMailbox(SENDER, SENDER_PASSWORD, ["INBOX", "Sent", "Drafts"]);
    await emptyMailbox(RECIPIENT, RECIPIENT_PASSWORD, ["INBOX"]);
    // Original recebida pelo remetente, para responder e encaminhar.
    const client = imap(SENDER, SENDER_PASSWORD);
    await client.connect();
    const original = [
      "From: =?UTF-8?Q?Jo=C3=A3o?= <destino@exemplo.com.br>",
      `To: ${SENDER}`,
      "Cc: Outra <outra@exemplo.com.br>",
      "Subject: =?UTF-8?Q?Or=C3=A7amento?=",
      "Message-ID: <original-123@exemplo.com.br>",
      "References: <inicio-1@exemplo.com.br>",
      "Date: Mon, 17 Nov 2026 10:00:00 +0000",
      "MIME-Version: 1.0",
      'Content-Type: multipart/mixed; boundary="b"',
      "",
      "--b",
      "Content-Type: text/plain; charset=utf-8",
      "Content-Transfer-Encoding: 8bit",
      "",
      "Segue a proposta de preço.",
      "--b",
      'Content-Type: application/pdf; name="proposta.pdf"',
      'Content-Disposition: attachment; filename="proposta.pdf"',
      "Content-Transfer-Encoding: base64",
      "",
      Buffer.from("%PDF proposta").toString("base64"),
      "--b--",
      "",
    ].join("\r\n");
    originalUid = (await client.append("INBOX", original))!.uid!;
    inboxValidity = String((await client.status("INBOX", { uidValidity: true })).uidValidity);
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
      label: "Envio Teste",
      email: SENDER,
      username: SENDER,
      password: SENDER_PASSWORD,
      imap: { host: HOST, port: IMAP_PORT, security: "none" },
      smtp: { host: HOST, port: SMTP_PORT, security: "none" },
    });
    accountId = created.json().account.id;
  }, 30_000);

  afterAll(async () => {
    await app?.close();
    db?.close();
  });

  const ref = () => ({ folder: "INBOX", uid: originalUid, uidValidity: inboxValidity });

  it("envia mensagem nova com acentos e anexo, e guarda cópia em Enviados", async () => {
    const up = await app.inject({
      method: "POST",
      url: "/api/uploads",
      cookies: { [SESSION_COOKIE]: cookie },
      headers: {
        [CSRF_HEADER]: csrf,
        "content-type": "application/octet-stream",
        "x-filename": encodeURIComponent("relatório.txt"),
        "x-content-type": "text/plain",
      },
      payload: Buffer.from("conteúdo do relatório"),
    });
    expect(up.statusCode).toBe(201);
    const res = await call("POST", `/api/accounts/${accountId}/send`, {
      to: `Destino <${RECIPIENT}>`,
      bcc: "oculto@exemplo.com.br",
      subject: "Cotação de preços",
      text: "Olá, segue a cotação.\nAbraços, José",
      uploads: [up.json().upload.id],
    });
    expect(res.statusCode).toBe(200);
    expect(res.json()).toMatchObject({ ok: true, sent: { saved: true, folder: "Sent", byServer: false } });

    const received = await waitFor(() => fetchAll(RECIPIENT, RECIPIENT_PASSWORD, "INBOX"), 1);
    const mail = received.find((m) => m.mail.subject === "Cotação de preços")!.mail;
    expect(mail.text).toContain("Abraços, José");
    expect(mail.html).toContain("Abraços, José");
    expect(mail.from?.value[0]).toMatchObject({ name: "Envio Teste", address: SENDER });
    expect(mail.headers.has("bcc")).toBe(false);
    expect(mail.attachments.map((a) => a.filename)).toEqual(["relatório.txt"]);
    expect(mail.attachments[0].content.toString()).toBe("conteúdo do relatório");

    const sent = await fetchAll(SENDER, SENDER_PASSWORD, "Sent");
    expect(sent).toHaveLength(1);
    expect(sent[0].flags?.has("\\Seen")).toBe(true);
    // A cópia guarda o Cco, para o remetente saber quem recebeu.
    expect(sent[0].mail.bcc).toBeDefined();

    // O anexo é apagado depois do envio: reutilizar o id falha.
    const again = await call("POST", `/api/accounts/${accountId}/send`, { to: RECIPIENT, uploads: [up.json().upload.id] });
    expect(again.json().field).toBe("uploads");
  });

  it("prepara a resposta e envia com In-Reply-To/References, marcando a original como respondida", async () => {
    const prep = await call(
      "GET",
      `/api/accounts/${accountId}/compose?mode=replyAll&folder=INBOX&uid=${originalUid}&uidValidity=${inboxValidity}`,
    );
    expect(prep.statusCode).toBe(200);
    const draft = prep.json().draft;
    expect(draft.subject).toBe("Re: Orçamento");
    expect(draft.to.map((a: { address: string }) => a.address)).toEqual([RECIPIENT]);
    expect(draft.cc.map((a: { address: string }) => a.address)).toEqual(["outra@exemplo.com.br"]);
    expect(draft.text).toContain("> Segue a proposta de preço.");

    const res = await call("POST", `/api/accounts/${accountId}/send`, {
      mode: "reply",
      original: ref(),
      to: RECIPIENT,
      subject: draft.subject,
      text: `Recebido!${draft.text}`,
    });
    expect(res.statusCode).toBe(200);
    const received = await waitFor(() => fetchAll(RECIPIENT, RECIPIENT_PASSWORD, "INBOX"), 2);
    const reply = received.find((m) => m.mail.subject === "Re: Orçamento")!.mail;
    expect(reply.inReplyTo).toBe("<original-123@exemplo.com.br>");
    expect(reply.references).toEqual(["<inicio-1@exemplo.com.br>", "<original-123@exemplo.com.br>"]);
    expect(reply.html).toContain("<blockquote");

    const inbox = await fetchAll(SENDER, SENDER_PASSWORD, "INBOX");
    expect(inbox.find((m) => m.uid === originalUid)!.flags?.has("\\Answered")).toBe(true);
  });

  it("encaminha com os anexos da original", async () => {
    const res = await call("POST", `/api/accounts/${accountId}/send`, {
      mode: "forward",
      original: ref(),
      forwardAttachments: true,
      to: RECIPIENT,
      subject: "Fwd: Orçamento",
      text: "Veja abaixo.",
    });
    expect(res.statusCode).toBe(200);
    const received = await waitFor(() => fetchAll(RECIPIENT, RECIPIENT_PASSWORD, "INBOX"), 3);
    const fwd = received.find((m) => m.mail.subject === "Fwd: Orçamento")!.mail;
    expect(fwd.attachments.map((a) => a.filename)).toEqual(["proposta.pdf"]);
    expect(fwd.attachments[0].content.toString()).toBe("%PDF proposta");
    expect(fwd.inReplyTo).toBeUndefined();
  });

  it("salva rascunho e substitui o anterior", async () => {
    const first = await call("POST", `/api/accounts/${accountId}/drafts`, { to: "", subject: "Rascunho", text: "versão 1" });
    expect(first.statusCode).toBe(200);
    const draft = first.json().draft;
    expect(draft).toMatchObject({ folder: "Drafts", uid: expect.any(Number) });
    const second = await call("POST", `/api/accounts/${accountId}/drafts`, {
      to: RECIPIENT,
      subject: "Rascunho",
      text: "versão 2",
      draft,
    });
    expect(second.statusCode).toBe(200);
    const drafts = await fetchAll(SENDER, SENDER_PASSWORD, "Drafts");
    const live = drafts.filter((d) => !d.flags?.has("\\Deleted"));
    expect(live).toHaveLength(1);
    expect(live[0].mail.text).toContain("versão 2");
    expect(live[0].flags?.has("\\Draft")).toBe(true);
  });

  it("não apaga mensagem fora de Rascunhos nem sem a flag \\Draft", async () => {
    // Referência a uma mensagem da Caixa de entrada passada como "rascunho anterior": nada é apagado.
    const res = await call("POST", `/api/accounts/${accountId}/drafts`, { subject: "Fora", text: "x", draft: ref() });
    expect(res.statusCode).toBe(200);
    const inbox = await fetchAll(SENDER, SENDER_PASSWORD, "INBOX");
    expect(inbox.some((m) => m.uid === originalUid && !m.flags?.has("\\Deleted"))).toBe(true);

    // Mensagem em Drafts sem \Draft (ex.: movida para lá): também fica.
    const c = imap(SENDER, SENDER_PASSWORD);
    await c.connect();
    let plainUid: number;
    let validity: string;
    try {
      const r = await c.append("Drafts", "From: a@b.com\r\nSubject: sem flag\r\nMessage-ID: <semflag@x>\r\n\r\ncorpo\r\n", ["\\Seen"]);
      plainUid = r!.uid!;
      validity = String(r!.uidValidity);
      expect(await removeDraft(c, { folder: "Drafts", uid: plainUid, uidValidity: validity })).toBe(false);
      expect(await removeDraft(c, { folder: "INBOX", uid: originalUid, uidValidity: inboxValidity })).toBe(false);
    } finally {
      await c.logout();
    }
    const drafts = await fetchAll(SENDER, SENDER_PASSWORD, "Drafts");
    expect(drafts.some((d) => d.uid === plainUid && !d.flags?.has("\\Deleted"))).toBe(true);
  });

  it("sem UIDPLUS, acha o UID do rascunho pelo Message-ID", async () => {
    const built = await buildMessage(
      buildMailOptions({ email: SENDER, label: "Envio Teste" }, { to: [], cc: [], bcc: [], subject: "Sem UIDPLUS", text: "t" }, {
        messageId: "<sem-uidplus-1@exemplo.com.br>",
      }),
    );
    const c = imap(SENDER, SENDER_PASSWORD);
    await c.connect();
    try {
      const real = c.append.bind(c);
      // Simula servidor sem UIDPLUS: o APPEND não devolve o UID.
      c.append = (async (...args: Parameters<typeof real>) => {
        await real(...args);
        return { destination: "Drafts" };
      }) as typeof c.append;
      const draft = await saveDraft(c, built);
      expect(draft).toMatchObject({ folder: "Drafts", uid: expect.any(Number) });
      const live = (await fetchAll(SENDER, SENDER_PASSWORD, "Drafts")).find((d) => d.uid === draft!.uid)!;
      expect(live.mail.messageId).toBe("<sem-uidplus-1@exemplo.com.br>");
    } finally {
      await c.logout();
    }
  });

  it("envio repetido com o mesmo clientId devolve o resultado anterior, sem enviar nem guardar de novo", async () => {
    const payload = { to: RECIPIENT, subject: "Idempotente", text: "uma vez só", clientId: "abcdef0123456789abcdef0123456789" };
    const first = await call("POST", `/api/accounts/${accountId}/send`, payload);
    expect(first.statusCode).toBe(200);
    expect(first.json().messageId).toBe("<mandai-abcdef0123456789abcdef0123456789@exemplo.com.br>");
    const second = await call("POST", `/api/accounts/${accountId}/send`, payload);
    expect(second.statusCode).toBe(200);
    expect(second.json()).toEqual(first.json());
    await waitFor(() => fetchAll(RECIPIENT, RECIPIENT_PASSWORD, "INBOX"), 1);
    const got = (await fetchAll(RECIPIENT, RECIPIENT_PASSWORD, "INBOX")).filter((m) => m.mail.subject === "Idempotente");
    expect(got).toHaveLength(1);
    const sent = (await fetchAll(SENDER, SENDER_PASSWORD, "Sent")).filter((m) => m.mail.subject === "Idempotente");
    expect(sent).toHaveLength(1);
  });

  it("falha depois do envio não deixa o clientId preso em andamento", async () => {
    const store = new UploadStore();
    store.remove = async () => {
      throw new Error("falha depois do envio");
    };
    const config = loadConfig({
      MANDAI_SECRET: "s".repeat(40),
      MANDAI_CLIENT_DIR: "/nao/existe",
      MANDAI_ALLOW_PRIVATE_MAIL_HOSTS: "true",
      MANDAI_ALLOW_INSECURE_MAIL: "true",
      MANDAI_EXTRA_MAIL_PORTS: `${IMAP_PORT},${SMTP_PORT}`,
    });
    const app2 = await buildApp({ config, db, auth: new AuthService(db, config.sessionTtlHours), uploads: store, mail: { connectionTimeoutMs: 5000, socketTimeoutMs: 10_000 } });
    try {
      const up = await app2.inject({
        method: "POST",
        url: "/api/uploads",
        cookies: { [SESSION_COOKIE]: cookie },
        headers: { [CSRF_HEADER]: csrf, "content-type": "application/octet-stream", "x-filename": "a.txt" },
        payload: Buffer.from("abc"),
      });
      expect(up.statusCode).toBe(201);
      const send = () =>
        app2.inject({
          method: "POST",
          url: `/api/accounts/${accountId}/send`,
          cookies: { [SESSION_COOKIE]: cookie },
          headers: { [CSRF_HEADER]: csrf },
          payload: { to: RECIPIENT, subject: "Falha tardia", text: "x", uploads: [up.json().upload.id], clientId: "fedcba9876543210fedcba9876543210" },
        });
      expect((await send()).statusCode).toBeGreaterThanOrEqual(500);
      const again = await send();
      expect(again.statusCode).toBe(200);
      expect(again.json()).toMatchObject({ ok: true, sent: { saved: false } });
    } finally {
      await app2.close();
    }
  });

  it("destinatário inválido não chega ao SMTP", async () => {
    const res = await call("POST", `/api/accounts/${accountId}/send`, { to: "ninguém", subject: "x", text: "y" });
    expect(res.statusCode).toBe(400);
    expect(res.json().field).toBe("to");
  });
});
