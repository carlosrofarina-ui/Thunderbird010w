import sanitizeHtml from "sanitize-html";

/**
 * Limpeza do HTML dos e-mails antes de ir para a tela.
 *
 * Camadas (o HTML limpo ainda é mostrado num iframe sandbox sem scripts e com CSP própria):
 * - Só tags e atributos de formatação; scripts, estilos em bloco, formulários, iframes, objetos, <base>, <meta>
 *   e <link> são removidos (com o conteúdo, no caso de <script>/<style>).
 * - Links só http(s) e mailto, abrindo em outra aba sem referer.
 * - Estilos inline com url(), @import, expression() etc. são descartados (evita rastreamento por CSS).
 * - Imagens externas ficam bloqueadas até o usuário pedir; imagens embutidas (cid:) viram data: URI.
 */

export interface SanitizeOptions {
  /** Mostrar imagens externas (https). */
  allowRemoteImages: boolean;
  /** Imagens embutidas, por Content-ID (sem < >), já como data: URI. */
  inlineImages?: Map<string, string>;
}

export interface SanitizedHtml {
  html: string;
  /** Quantas imagens externas foram bloqueadas (inclui pixels de rastreamento). */
  blockedImages: number;
}

const ALLOWED_TAGS = [
  "a", "abbr", "address", "article", "aside", "b", "bdi", "bdo", "blockquote", "br", "caption", "center", "cite",
  "code", "col", "colgroup", "dd", "del", "details", "dfn", "div", "dl", "dt", "em", "figcaption", "figure", "font",
  "footer", "h1", "h2", "h3", "h4", "h5", "h6", "header", "hr", "i", "img", "ins", "kbd", "li", "main", "mark", "nav",
  "ol", "p", "pre", "q", "s", "samp", "section", "small", "span", "strike", "strong", "sub", "summary", "sup", "table",
  "tbody", "td", "tfoot", "th", "thead", "time", "tr", "tt", "u", "ul", "var", "wbr",
];

const CELL_ATTRS = ["align", "valign", "width", "height", "bgcolor", "colspan", "rowspan", "nowrap"];

const ALLOWED_ATTRIBUTES: sanitizeHtml.IOptions["allowedAttributes"] = {
  "*": ["style", "align", "dir", "title", "lang"],
  a: ["href", "name", "target", "rel"],
  img: ["src", "alt", "width", "height", "border"],
  table: ["width", "height", "border", "cellpadding", "cellspacing", "bgcolor", "align"],
  td: CELL_ATTRS,
  th: CELL_ATTRS,
  tr: ["align", "valign", "bgcolor", "height"],
  col: ["width", "span", "align"],
  colgroup: ["width", "span"],
  font: ["color", "size", "face"],
  ol: ["start", "type"],
  li: ["value"],
  blockquote: ["cite"],
  time: ["datetime"],
};

/** CSS que pode carregar recursos externos ou executar algo em navegadores antigos. */
const DANGEROUS_CSS = /url\s*\(|image-set\s*\(|@import|expression\s*\(|javascript:|vbscript:|behavior\s*:|-moz-binding|\\/i;

/** data: só de imagens raster (SVG fica de fora). */
const SAFE_DATA_IMAGE = /^data:image\/(png|jpe?g|gif|webp|bmp);base64,[a-z0-9+/=\s]+$/i;

export function sanitizeEmailHtml(html: string, options: SanitizeOptions): SanitizedHtml {
  let blockedImages = 0;

  const clean = sanitizeHtml(html, {
    allowedTags: ALLOWED_TAGS,
    allowedAttributes: ALLOWED_ATTRIBUTES,
    allowedSchemes: ["http", "https", "mailto"],
    allowedSchemesByTag: { img: ["https", "data"] },
    allowedSchemesAppliedToAttributes: ["href", "src", "cite"],
    allowProtocolRelative: false,
    // Mantém o texto do estilo como está; o filtro abaixo decide se fica.
    parseStyleAttributes: false,
    disallowedTagsMode: "discard",
    transformTags: {
      "*": (tagName, attribs) => {
        const style = attribs.style;
        if (style !== undefined && (DANGEROUS_CSS.test(style) || style.length > 4000)) delete attribs.style;
        return { tagName, attribs };
      },
      a: (tagName, attribs) => ({
        tagName,
        attribs: { ...attribs, target: "_blank", rel: "noopener noreferrer nofollow" },
      }),
      img: (tagName, attribs) => {
        const result = { ...attribs };
        const src = (attribs.src ?? "").trim();
        delete result.src;
        if (/^cid:/i.test(src)) {
          let id: string;
          try {
            id = decodeURIComponent(src.slice(4));
          } catch {
            id = src.slice(4); // %-escape malformado: usa como veio (só serve de chave de busca)
          }
          const data = options.inlineImages?.get(id.replace(/^<|>$/g, "").toLowerCase());
          if (data) result.src = data;
        } else if (/^data:/i.test(src)) {
          if (SAFE_DATA_IMAGE.test(src)) result.src = src;
        } else if (/^https?:\/\//i.test(src)) {
          if (options.allowRemoteImages && /^https:\/\//i.test(src)) result.src = src;
          else blockedImages += 1;
        }
        if (!result.src) result.alt = result.alt ? `[imagem: ${result.alt}]` : "";
        return { tagName, attribs: result };
      },
    },
    exclusiveFilter: (frame) => frame.tag === "img" && !frame.attribs.src && !frame.attribs.alt,
  });

  return { html: clean, blockedImages };
}
