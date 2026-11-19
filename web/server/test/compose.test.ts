import { afterEach, describe, expect, it } from "vitest";
import { buildApp, CSRF_HEADER, SESSION_COOKIE } from "../src/app.js";
import { AuthService } from "../src/auth.js";
import { loadConfig } from "../src/config.js";
import { openDatabase } from "../src/db.js";
import {
  buildMailOptions,
  buildMessage,
  forwardSubject,
  messageIds,
  originalText,
  parseRecipients,
  prepareFromOriginal,
  replySubject,
  serverSavesSent,
  textToHtml,
  validateComposeInput,
} from "../src/mail/compose.js";
import type { ParsedMessage } from "../src/mail/read.js";
import { safeContentType, UploadStore } from "../src/mail/uploads.js";

const original = (over: Partial<ParsedMessage> = {}): ParsedMessage => ({
  subject: "Orçamento",
  from: { name: "João", address: "joao@exemplo.com.br" },
  to: [
    { name: "Eu", address: "eu@exemplo.com.br" },
    { name: "Ana", address: "ana@exemplo.com.br" },
  ],
  cc: [{ name: "Bia", address: "bia@exemplo.com.br" }],
  replyTo: [],
  date: "2026-11-17T13:00:00.000Z",
  text: "Linha 1\nLinha 2",
  html: null,
  inlineImages: new Map(),
  ...over,
});

describe("destinatários", () => {
  it("aceita nomes, vírgulas e ponto e vírgula", () => {
    expect(parseRecipients('João <joao@exemplo.com.br>, "Silva, Ana" <ana@ex.com>; bia@ex.com')).toEqual([
      { name: "João", address: "joao@exemplo.com.br" },
      { name: "Silva, Ana", address: "ana@ex.com" },
      { name: "", address: "bia@ex.com" },
    ]);
    expect(parseRecipients("  ")).toEqual([]);
  });

  it.each(["sem-arroba", "a@b", "a@b.com\r\nBcc: x@y.com", "<>", "joao@exemplo.com.br, ruim"])("recusa %j", (raw) => {
    expect(parseRecipients(raw)).toBeNull();
  });
});

describe("texto para HTML", () => {
  it("escapa tudo e transforma citação em blockquote", () => {
    const html = textToHtml('Olá <script>alert(1)</script> & "aspas"\n> citado <b>\n>> duplo');
    expect(html).not.toContain("<script>");
    expect(html).not.toContain("<b>");
    expect(html).toContain("&#60;script&#62;");
    expect(html).toContain("&#38;");
    expect(html.match(/<blockquote/g)).toHaveLength(2);
  });
});

describe("assuntos e citação", () => {
  it("não repete prefixos", () => {
    expect(replySubject("Oi")).toBe("Re: Oi");
    expect(replySubject("RES: Oi")).toBe("RES: Oi");
    expect(forwardSubject("Fwd: Oi")).toBe("Fwd: Oi");
    expect(forwardSubject("Oi")).toBe("Fwd: Oi");
  });

  it("responder vai para Reply-To ou remetente, com a original citada", () => {
    const d = prepareFromOriginal("reply", original({ replyTo: [{ name: "", address: "vendas@ex.com" }] }), "eu@exemplo.com.br", []);
    expect(d.to).toEqual([{ name: "", address: "vendas@ex.com" }]);
    expect(d.cc).toEqual([]);
    expect(d.subject).toBe("Re: Orçamento");
    expect(d.text).toContain("> Linha 1\n> Linha 2");
  });

  it("responder a todos inclui todos menos eu, sem repetir", () => {
    const d = prepareFromOriginal("replyAll", original(), "EU@exemplo.com.br", []);
    expect(d.to.map((a) => a.address)).toEqual(["joao@exemplo.com.br", "ana@exemplo.com.br"]);
    expect(d.cc.map((a) => a.address)).toEqual(["bia@exemplo.com.br"]);
  });

  it("encaminhar tem cabeçalho da original e lista os anexos", () => {
    const atts = [{ part: "2", filename: "a.pdf", size: 10 }];
    const d = prepareFromOriginal("forward", original(), "eu@exemplo.com.br", atts);
    expect(d.to).toEqual([]);
    expect(d.subject).toBe("Fwd: Orçamento");
    expect(d.text).toContain("Mensagem encaminhada");
    expect(d.text).toContain("De: João <joao@exemplo.com.br>");
    expect(d.attachments).toEqual(atts);
  });

  it("original só em HTML vira texto sem tags", () => {
    expect(originalText(original({ text: "", html: "<p>Olá&nbsp;<b>mundo</b></p><script>x()</script>" }))).toBe("Olá mundo");
  });

  it("extrai IDs de References", () => {
    expect(messageIds("<a@x> <b@y>\r\n <c@z> lixo")).toEqual(["<a@x>", "<b@y>", "<c@z>"]);
  });
});

describe("validação do envio", () => {
  it("exige destinatário só para enviar", () => {
    expect(validateComposeInput({ to: "", subject: "x", text: "y" }, true)).toEqual({ ok: false, field: "recipients" });
    expect(validateComposeInput({ to: "", subject: "x", text: "y" }, false).ok).toBe(true);
  });

  it("recusa quebra de linha no assunto, modo inválido e resposta sem original", () => {
    expect(validateComposeInput({ to: "a@b.com", subject: "x\r\nBcc: y@z.com" }, true)).toEqual({ ok: false, field: "subject" });
    expect(validateComposeInput({ to: "a@b.com", mode: "spam" }, true)).toEqual({ ok: false, field: "mode" });
    expect(validateComposeInput({ to: "a@b.com", mode: "reply" }, true)).toEqual({ ok: false, field: "original" });
    expect(validateComposeInput({ to: "a@b.com", uploads: ["../etc/passwd"] }, true)).toEqual({ ok: false, field: "uploads" });
  });

  it("limita a 100 destinatários", () => {
    const many = Array.from({ length: 101 }, (_, i) => `p${i}@ex.com`).join(",");
    expect(validateComposeInput({ to: many }, true)).toEqual({ ok: false, field: "recipients_limit" });
  });

  it("anexos da original só ao encaminhar", () => {
    const ref = { folder: "INBOX", uid: 3, uidValidity: "1" };
    const r = validateComposeInput({ to: "a@b.com", mode: "reply", original: ref, forwardAttachments: true }, true);
    expect(r.ok && r.value.forwardAttachments).toBe(false);
  });
});

describe("montagem da mensagem", () => {
  it("UTF-8 no assunto/corpo, cabeçalhos de resposta, Cco fora do envio e dentro da cópia", async () => {
    const opts = buildMailOptions(
      { email: "eu@exemplo.com.br", label: "Eu Mesmo" },
      {
        to: [{ name: "João", address: "joao@ex.com" }],
        cc: [],
        bcc: [{ name: "", address: "oculto@ex.com" }],
        subject: "Re: Cotação de preços",
        text: "Olá, ação <b>",
      },
      { inReplyTo: "<orig@ex.com>", references: ["<a@ex.com>", "<orig@ex.com>"] },
    );
    const built = await buildMessage(opts);
    const raw = built.raw.toString("utf8");
    expect(raw).toMatch(/^Subject: =\?UTF-8\?/m);
    expect(raw).toContain("In-Reply-To: <orig@ex.com>");
    expect(raw).toContain("References: <a@ex.com> <orig@ex.com>");
    expect(raw).not.toMatch(/^Bcc:/m);
    expect(built.rawWithBcc.toString("utf8")).toMatch(/^Bcc: oculto@ex\.com/m);
    expect(built.envelope).toEqual({ from: "eu@exemplo.com.br", to: ["joao@ex.com", "oculto@ex.com"] });
    expect(raw).toContain("text/html");
    expect(raw).toContain("a=C3=A7=C3=A3o &#60;b&#62;</div>");
  });

  it("Gmail guarda o enviado sozinho", () => {
    const s = (h: string) => ({ host: h, port: 993, security: "tls" as const });
    expect(serverSavesSent({ imap: s("imap.gmail.com"), smtp: s("smtp.gmail.com") })).toBe(true);
    expect(serverSavesSent({ imap: s("imap.uol.com.br"), smtp: s("smtps.uol.com.br") })).toBe(false);
  });
});

describe("anexos enviados", () => {
  let store: UploadStore | undefined;
  afterEach(() => store?.close());

  it("limita por usuário, não deixa outro usuário usar e expira", async () => {
    let t = 0;
    store = new UploadStore(() => t, { maxBytesPerUser: 10, maxFilesPerUser: 2, ttlMs: 1000 });
    const a = await store.add(1, "../../relatório.pdf", "application/pdf", Buffer.from("12345"));
    expect(a.filename).not.toContain("/");
    await expect(store.add(1, "b", "", Buffer.from("123456"))).rejects.toMatchObject({ code: "anexos_grandes" });
    await expect(store.add(1, "c", "", Buffer.alloc(0))).rejects.toMatchObject({ code: "anexo_vazio" });
    expect(store.resolve(2, [a.id])).toBeNull();
    expect(store.resolve(1, [a.id])?.[0].size).toBe(5);
    t = 2000;
    expect(store.resolve(1, [a.id])).toBeNull();
  });

  it("tipo de conteúdo só no formato tipo/subtipo", () => {
    expect(safeContentType("image/PNG")).toBe("image/png");
    expect(safeContentType("text/html\r\nX: y")).toBe("application/octet-stream");
  });
});

describe("rotas de escrita", () => {
  it("upload exige sessão e CSRF; limite de envios por hora dá 429", async () => {
    const db = openDatabase(":memory:");
    const config = loadConfig({ MANDAI_SECRET: "s".repeat(40), MANDAI_CLIENT_DIR: "/nao/existe" });
    const auth = new AuthService(db, config.sessionTtlHours);
    await auth.ensureInitialAdmin("admin", "senha-forte-123");
    const app = await buildApp({ config, db, auth, sendsPerHour: 1, mail: { resolver: async () => ["10.0.0.1"] } });
    try {
      const login = await app.inject({ method: "POST", url: "/api/login", payload: { username: "admin", password: "senha-forte-123" } });
      const cookie = login.cookies.find((c) => c.name === SESSION_COOKIE)!.value;
      const csrf = login.json().csrfToken as string;
      const headers = { [CSRF_HEADER]: csrf };

      const noCsrf = await app.inject({
        method: "POST",
        url: "/api/uploads",
        cookies: { [SESSION_COOKIE]: cookie },
        headers: { "content-type": "application/octet-stream" },
        payload: Buffer.from("x"),
      });
      expect(noCsrf.statusCode).toBe(403);
      const anon = await app.inject({
        method: "POST",
        url: "/api/uploads",
        headers: { "content-type": "application/octet-stream" },
        payload: Buffer.from("x"),
      });
      expect(anon.statusCode).toBe(401);

      const up = await app.inject({
        method: "POST",
        url: "/api/uploads",
        cookies: { [SESSION_COOKIE]: cookie },
        headers: { ...headers, "content-type": "application/octet-stream", "x-filename": encodeURIComponent("ação.txt") },
        payload: Buffer.from("conteúdo"),
      });
      expect(up.statusCode).toBe(201);
      expect(up.json().upload).toMatchObject({ filename: "ação.txt", contentType: "application/octet-stream" });

      const created = await app.inject({
        method: "POST",
        url: "/api/accounts",
        cookies: { [SESSION_COOKIE]: cookie },
        headers,
        payload: {
          label: "T",
          email: "eu@exemplo.com.br",
          username: "eu",
          password: "x",
          imap: { host: "imap.exemplo.com.br", port: 993, security: "tls" },
          smtp: { host: "smtp.exemplo.com.br", port: 465, security: "tls" },
        },
      });
      const id = created.json().account.id;
      const send = () =>
        app.inject({
          method: "POST",
          url: `/api/accounts/${id}/send`,
          cookies: { [SESSION_COOKIE]: cookie },
          headers,
          payload: { to: "a@ex.com", subject: "Oi", text: "x" },
        });
      // Host interno: recusado (SSRF), mas conta como tentativa de envio.
      expect((await send()).json().error).toBe("host_nao_permitido");
      const second = await send();
      expect(second.statusCode).toBe(429);
      expect(second.json().error).toBe("muitos_envios");

      const bad = await app.inject({
        method: "POST",
        url: `/api/accounts/${id}/send`,
        cookies: { [SESSION_COOKIE]: cookie },
        headers,
        payload: { to: "a@ex.com", uploads: ["0".repeat(32)] },
      });
      expect(bad.json().field).toBe("uploads");
    } finally {
      await app.close();
      db.close();
    }
  });
});
