import { describe, expect, it } from "vitest";
import { fixMissingCharsets, guessCharset } from "../src/mail/charset.js";
import {
  cleanHtml,
  collectAttachments,
  deleteMessage,
  DeleteNotSupportedError,
  isoDate,
  parseMessage,
  safeFilename,
  type ParsedMessage,
} from "../src/mail/read.js";
import { ParsedCache, parsedCacheKey } from "../src/mail/cache.js";
import { bodyCsp, contentDisposition } from "../src/mail/routes.js";
import { sanitizeEmailHtml } from "../src/mail/sanitize.js";

const clean = (html: string, allowRemoteImages = false, inlineImages?: Map<string, string>) =>
  sanitizeEmailHtml(html, { allowRemoteImages, inlineImages });

describe("limpeza do HTML do e-mail", () => {
  it.each([
    ["<script>alert(1)</script><p>oi</p>", "<p>oi</p>"],
    ['<img src="x" onerror="alert(1)">', ""],
    ['<a href="javascript:alert(1)">x</a>', '<a target="_blank" rel="noopener noreferrer nofollow">x</a>'],
    ['<a href="  JaVaScRiPt:alert(1)">x</a>', '<a target="_blank" rel="noopener noreferrer nofollow">x</a>'],
    ["<iframe src=\"https://mal.example\"></iframe><p>a</p>", "<p>a</p>"],
    ['<form action="https://mal.example"><input name="senha"></form>', ""],
    ["<object data=\"x.swf\"></object><embed src=\"x\">", ""],
    ['<svg><script>alert(1)</script></svg>', ""],
    ["<style>@import url(https://rastreio.example/a.css); body{}</style><p>t</p>", "<p>t</p>"],
    ['<link rel="stylesheet" href="https://rastreio.example/a.css"><base href="https://mal.example/">', ""],
    ['<meta http-equiv="refresh" content="0;url=https://mal.example">', ""],
    ['<div onclick="alert(1)" onmouseover="x()">t</div>', "<div>t</div>"],
    ['<math><mtext><table><mglyph><style><img src=x onerror=alert(1)>', "<table></table>"],
    ['<noscript><p title="</noscript><img src=x onerror=alert(1)>">', '<p title="&lt;/noscript&gt;&lt;img src=x onerror=alert(1)&gt;"></p>'],
  ])("remove código perigoso: %s", (input, expected) => {
    expect(clean(input).html).toBe(expected);
  });

  it("mantém formatação comum de e-mail", () => {
    const html =
      '<table width="600" cellpadding="0"><tr><td align="center" style="color:#333;font-size:14px">' +
      '<font color="red"><b>Olá</b></font> <a href="https://exemplo.com.br/x">link</a></td></tr></table>';
    const out = clean(html).html;
    expect(out).toContain('<table width="600" cellpadding="0">');
    expect(out).toContain('style="color:#333;font-size:14px"');
    expect(out).toContain('<font color="red"><b>Olá</b></font>');
    expect(out).toContain('href="https://exemplo.com.br/x" target="_blank" rel="noopener noreferrer nofollow"');
  });

  it("descarta estilos que carregam recursos ou fogem do filtro", () => {
    for (const style of [
      "background:url(https://rastreio.example/p.gif)",
      "background-image: URL( 'x' )",
      "width: expression(alert(1))",
      "behavior: url(x.htc)",
      "background: \\75 rl(https://x)",
      "background-image: image-set('x.png' 1x)",
    ]) {
      expect(clean(`<div style="${style}">t</div>`).html).toBe("<div>t</div>");
    }
  });

  it("bloqueia imagens externas e pixels de rastreamento por padrão", () => {
    const html =
      '<p>Oferta</p><img src="https://rastreio.example/pixel.gif" width="1" height="1">' +
      '<img src="http://loja.example/banner.png" alt="Banner">';
    const out = clean(html);
    expect(out.blockedImages).toBe(2);
    expect(out.html).not.toContain("rastreio.example");
    expect(out.html).not.toContain("loja.example");
    expect(out.html).toContain('alt="[imagem: Banner]"');
  });

  it("mostra imagens https quando o usuário pede (http continua bloqueado)", () => {
    const html = '<img src="https://loja.example/a.png" alt="A"><img src="http://loja.example/b.png" alt="B">';
    const out = clean(html, true);
    expect(out.html).toContain('src="https://loja.example/a.png"');
    expect(out.html).not.toContain("http://loja.example/b.png");
    expect(out.blockedImages).toBe(1);
  });

  it("troca cid: pela imagem embutida e aceita só data: de imagens raster", () => {
    const png = "data:image/png;base64,iVBORw0KGgo=";
    const out = clean(
      `<img src="cid:logo@empresa"><img src="data:image/svg+xml;base64,PHN2Zz4=" alt="s"><img src="${png}">`,
      false,
      new Map([["logo@empresa", png]]),
    );
    expect(out.html).toBe(`<img src="${png}" /><img alt="[imagem: s]" /><img src="${png}" />`);
    expect(out.blockedImages).toBe(0);
  });

  it("links javascript:/data:/vbscript: perdem o href", () => {
    for (const href of ["javascript:alert(1)", "data:text/html,<script>x()</script>", "vbscript:x", "java&#09;script:x"]) {
      const out = clean(`<a href="${href}">x</a>`).html;
      expect(out).toBe('<a target="_blank" rel="noopener noreferrer nofollow">x</a>');
    }
  });

  it("estilo com url() em links e imagens é descartado", () => {
    expect(clean('<a href="https://ok.example" style="background:url(https://r.example/a)">x</a>').html).not.toContain(
      "r.example",
    );
    const img = clean('<img src="cid:a" alt="x" style="background-image:url(https://r.example/b)">').html;
    expect(img).not.toContain("r.example");
    expect(img).not.toContain("style");
  });

  it("cid: com %-escape malformado não derruba a limpeza", () => {
    const out = clean('<img src="cid:%E0%A4%A" alt="logo"><p>ok</p>', false, new Map([["x", "data:image/png;base64,AA=="]]));
    expect(out.html).toBe('<img alt="[imagem: logo]" /><p>ok</p>');
  });

  it("remove srcset e atributos de URL fora da lista", () => {
    const out = clean('<img src="cid:x" srcset="https://rastreio.example/a.png 2x"><td background="https://x/y.png">t</td>');
    expect(out.html).not.toContain("rastreio.example");
    expect(out.html).not.toContain("background");
  });
});

describe("charset ausente", () => {
  const latin1 = (s: string) => Buffer.from(s, "latin1");

  it("adivinha UTF-8 quando válido, senão windows-1252", () => {
    expect(guessCharset(Buffer.from("ação", "utf8"))).toBe("utf-8");
    expect(guessCharset(latin1("ação"))).toBe("windows-1252");
    expect(guessCharset(Buffer.from("plain ascii"))).toBe("utf-8");
  });

  it("texto 8bit em Latin-1 sem charset sai com acentos certos", async () => {
    const raw = Buffer.concat([
      Buffer.from("Subject: x\r\nContent-Type: text/plain\r\nContent-Transfer-Encoding: 8bit\r\n\r\n"),
      latin1("Olá, ação e preço\r\n"),
    ]);
    const parsed = await parseMessage(raw);
    expect(parsed.text.trim()).toBe("Olá, ação e preço");
    expect(parsed.text).not.toContain("�");
  });

  it("UTF-8 sem charset continua UTF-8", async () => {
    const raw = Buffer.from("Subject: x\r\nContent-Type: text/plain\r\n\r\nOlá ação\r\n", "utf8");
    expect((await parseMessage(raw)).text.trim()).toBe("Olá ação");
  });

  it("quoted-printable e HTML em multipart sem charset", async () => {
    const raw = Buffer.from(
      [
        "Subject: =?ISO-8859-1?Q?Promo=E7=E3o?=",
        'Content-Type: multipart/alternative; boundary="b"',
        "",
        "--b",
        "Content-Type: text/plain",
        "Content-Transfer-Encoding: quoted-printable",
        "",
        "Pre=E7o especial",
        "--b",
        "Content-Type: text/html",
        "Content-Transfer-Encoding: quoted-printable",
        "",
        "<p>Pre=E7o <b>especial</b></p><script>x()</script>",
        "--b--",
        "",
      ].join("\r\n"),
      "latin1",
    );
    const parsed = await parseMessage(raw);
    expect(parsed.subject).toBe("Promoção");
    expect(parsed.text.trim()).toBe("Preço especial");
    expect(cleanHtml(parsed, false)?.html).toBe("<p>Preço <b>especial</b></p>");
  });

  it("não mexe em partes com charset declarado nem em mensagens sem acento", async () => {
    const raw = Buffer.from("Subject: x\r\nContent-Type: text/plain; charset=utf-8\r\n\r\nabc\r\n");
    expect((await fixMissingCharsets(raw)).toString()).toBe(raw.toString());
  });
});

describe("anexos", () => {
  it("lista anexos pela estrutura, ignorando imagens inline e corpo de texto", () => {
    const structure = {
      type: "multipart/mixed",
      childNodes: [
        { part: "1", type: "text/plain", size: 10 },
        { part: "2", type: "image/png", disposition: "inline", dispositionParameters: { filename: "logo.png" }, size: 5 },
        { part: "3", type: "application/pdf", disposition: "attachment", dispositionParameters: { filename: "boleto.pdf" }, size: 99 },
        { part: "4", type: "application/zip", parameters: { name: "../../etc/passwd" }, size: 1 },
      ],
    };
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    expect(collectAttachments(structure as any)).toEqual([
      { part: "3", filename: "boleto.pdf", contentType: "application/pdf", size: 99 },
      { part: "4", filename: "_.._etc_passwd", contentType: "application/zip", size: 1 },
    ]);
  });

  it("nomes de arquivo seguros e Content-Disposition com UTF-8", () => {
    expect(safeFilename('a"b\\c/d\r\n.pdf')).toBe("a_b_c_d_.pdf");
    expect(safeFilename("...")).toBe("anexo");
    expect(contentDisposition("relatório ação.pdf")).toBe(
      "attachment; filename=\"relatorio acao.pdf\"; filename*=UTF-8''relat%C3%B3rio%20a%C3%A7%C3%A3o.pdf",
    );
  });
});

describe("datas e mensagem analisada", () => {
  it("data inválida vira null (sem RangeError)", async () => {
    expect(isoDate("isso não é data")).toBeNull();
    expect(isoDate(new Date("x"))).toBeNull();
    expect(isoDate(undefined)).toBeNull();
    expect(isoDate("2026-11-19T10:00:00Z")).toBe("2026-11-19T10:00:00.000Z");
    const parsed = await parseMessage(Buffer.from("Subject: x\r\nDate: 99 Foo 2026 99:99\r\n\r\noi\r\n"));
    expect(parsed.date).toBeNull();
  });

  it("não guarda o conteúdo de anexos, só imagens embutidas pequenas", async () => {
    const big = Buffer.alloc(3 * 1024 * 1024, 1).toString("base64");
    const raw = Buffer.from(
      [
        'Content-Type: multipart/mixed; boundary="b"',
        "",
        "--b",
        "Content-Type: text/html; charset=utf-8",
        "",
        '<p>oi</p><img src="cid:logo@x">',
        "--b",
        "Content-Type: image/png",
        "Content-ID: <logo@x>",
        "Content-Transfer-Encoding: base64",
        "",
        "iVBORw0KGgo=",
        "--b",
        "Content-Type: image/png",
        "Content-ID: <grande@x>",
        "Content-Transfer-Encoding: base64",
        "",
        big,
        "--b",
        'Content-Type: application/pdf; name="a.pdf"',
        "Content-Transfer-Encoding: base64",
        "",
        big,
        "--b--",
        "",
      ].join("\r\n"),
    );
    const parsed = await parseMessage(raw);
    expect([...parsed.inlineImages.keys()]).toEqual(["logo@x"]);
    expect(cleanHtml(parsed, false)?.html).toBe('<p>oi</p><img src="data:image/png;base64,iVBORw0KGgo=" />');
    expect(Object.keys(parsed)).not.toContain("attachments");
  });

  it("CSP do corpo: sem scripts, imagens https só quando pedido", () => {
    expect(bodyCsp(false)).toContain("img-src data:;");
    expect(bodyCsp(true)).toContain("img-src data: https:;");
    expect(bodyCsp(true)).toContain("default-src 'none'");
    expect(bodyCsp(true)).toContain("frame-ancestors 'self'");
    expect(bodyCsp(true)).toMatch(/sandbox allow-popups allow-popups-to-escape-sandbox$/);
  });
});

/** Cliente IMAP falso: só o que deleteMessage usa. */
function fakeClient(capabilities: string[], folders: { path: string; name: string; specialUse?: string }[]) {
  const calls: string[] = [];
  const client = {
    capabilities: new Map(capabilities.map((c) => [c, true])),
    mailbox: { uidValidity: 7n },
    list: async () => folders.map((f) => ({ ...f, flags: new Set<string>() })),
    getMailboxLock: async () => ({ release: () => undefined }),
    fetchOne: async () => ({ uid: 5 }),
    messageMove: async () => {
      calls.push("move");
      return { uidMap: new Map() };
    },
    messageCopy: async () => {
      calls.push("copy");
      return { uidMap: new Map() };
    },
    messageFlagsAdd: async (_r: string, flags: string[]) => {
      calls.push(`flags+${flags.join(",")}`);
      return true;
    },
    messageDelete: async () => {
      calls.push("delete");
      return true;
    },
  };
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  return { client: client as any, calls };
}

describe("excluir conforme as extensões do servidor", () => {
  const ref = { folder: "INBOX", uid: 5, uidValidity: "7" };
  const trash = [{ path: "INBOX", name: "INBOX" }, { path: "Lixeira", name: "Lixeira" }];

  it("com MOVE, move para a Lixeira", async () => {
    const { client, calls } = fakeClient(["MOVE", "UIDPLUS"], trash);
    expect(await deleteMessage(client, ref, false)).toEqual({ result: "movida", trash: "Lixeira" });
    expect(calls).toEqual(["move"]);
  });

  it("só com UIDPLUS, ainda usa o move do imapflow (COPY + UID EXPUNGE só desta)", async () => {
    const { client, calls } = fakeClient(["UIDPLUS"], trash);
    expect(await deleteMessage(client, ref, false)).toEqual({ result: "movida", trash: "Lixeira" });
    expect(calls).toEqual(["move"]);
  });

  it("sem MOVE nem UIDPLUS, copia e marca \\Deleted sem EXPUNGE", async () => {
    const { client, calls } = fakeClient([], trash);
    expect(await deleteMessage(client, ref, false)).toEqual({ result: "copiada", trash: "Lixeira" });
    expect(calls).toEqual(["copy", "flags+\\Deleted"]);
  });

  it("sem Lixeira e sem UIDPLUS, recusa a exclusão definitiva", async () => {
    const { client, calls } = fakeClient(["MOVE"], [{ path: "INBOX", name: "INBOX" }]);
    await expect(deleteMessage(client, ref, true)).rejects.toBeInstanceOf(DeleteNotSupportedError);
    expect(calls).toEqual([]);
  });

  it("sem Lixeira e com UIDPLUS, exclui só com confirmação", async () => {
    const { client, calls } = fakeClient(["UIDPLUS"], [{ path: "INBOX", name: "INBOX" }]);
    await expect(deleteMessage(client, ref, false)).rejects.toMatchObject({ code: "confirmar_exclusao" });
    expect(await deleteMessage(client, ref, true)).toEqual({ result: "excluida" });
    expect(calls).toEqual(["delete"]);
  });
});

describe("cache das mensagens analisadas", () => {
  const msg = (text: string): ParsedMessage => ({
    subject: "s",
    from: null,
    to: [],
    cc: [],
    replyTo: [],
    date: null,
    text,
    html: null,
    inlineImages: new Map(),
  });

  it("expira pelo TTL", () => {
    let t = 0;
    const cache = new ParsedCache({ ttlMs: 60_000, maxEntries: 20, maxBytes: 1_000_000 }, () => t);
    cache.set("a", msg("oi"));
    t = 59_999;
    expect(cache.get("a")?.text).toBe("oi");
    t = 60_000;
    expect(cache.get("a")).toBeUndefined();
    expect(cache.bytes).toBe(0);
  });

  it("respeita o máximo de entradas (sai a usada há mais tempo)", () => {
    const cache = new ParsedCache({ ttlMs: 60_000, maxEntries: 2, maxBytes: 1_000_000 });
    cache.set("a", msg("1"));
    cache.set("b", msg("2"));
    cache.get("a");
    cache.set("c", msg("3"));
    expect(cache.get("b")).toBeUndefined();
    expect(cache.get("a")?.text).toBe("1");
    expect(cache.size).toBe(2);
  });

  it("respeita o máximo de bytes e não guarda o que não cabe", () => {
    const cache = new ParsedCache({ ttlMs: 60_000, maxEntries: 20, maxBytes: 100 });
    cache.set("a", msg("x".repeat(30)));
    cache.set("b", msg("y".repeat(30)));
    expect(cache.get("a")).toBeUndefined();
    expect(cache.get("b")).toBeDefined();
    cache.set("grande", msg("z".repeat(200)));
    expect(cache.get("grande")).toBeUndefined();
    expect(cache.bytes).toBeLessThanOrEqual(100);
  });

  it("chave separa conta, pasta, UIDVALIDITY e UID", () => {
    const keys = new Set([
      parsedCacheKey(1, "INBOX", "7", 5),
      parsedCacheKey(2, "INBOX", "7", 5),
      parsedCacheKey(1, "Arquivo", "7", 5),
      parsedCacheKey(1, "INBOX", "8", 5),
      parsedCacheKey(1, "INBOX", "7", 6),
    ]);
    expect(keys.size).toBe(5);
  });
});

describe("análise com tempo limite", () => {
  it("desiste depois do tempo limite com erro em pt-BR", async () => {
    const big = Buffer.from(
      ["Subject: x", "Content-Type: text/plain; charset=utf-8", "", "linha de texto ".repeat(400_000), ""].join("\r\n"),
    );
    await expect(parseMessage(big, 1)).rejects.toMatchObject({ code: "falha_leitura" });
  });
});
