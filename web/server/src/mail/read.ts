import type { FetchMessageObject, ImapFlow, MessageStructureObject } from "imapflow";
import { MailParser, type AddressObject, type AttachmentStream, type MessageText } from "mailparser";
import type { ParsedCache } from "./cache.js";
import { fixMissingCharsets } from "./charset.js";
import { FolderChangedError, MailError, type Address } from "./client.js";
import { sanitizeEmailHtml } from "./sanitize.js";

/** Maior mensagem analisada inteira para leitura; acima disso só a lista de anexos aparece. */
export const MAX_MESSAGE_BYTES = 10 * 1024 * 1024;
/** Tempo máximo para analisar uma mensagem. */
export const PARSE_TIMEOUT_MS = 20_000;
/** Maior anexo que o servidor entrega para download. */
export const MAX_ATTACHMENT_BYTES = 30 * 1024 * 1024;
/** Imagens embutidas (cid:) viram data: URI até este tamanho, cada uma e no total. */
const MAX_INLINE_IMAGE_BYTES = 2 * 1024 * 1024;
const MAX_INLINE_TOTAL_BYTES = 8 * 1024 * 1024;
const INLINE_IMAGE_TYPES = new Set(["image/png", "image/jpeg", "image/jpg", "image/gif", "image/webp", "image/bmp"]);

export class MessageNotFoundError extends MailError {
  constructor() {
    super("mensagem_nao_encontrada", "Mensagem não encontrada. Ela pode ter sido movida ou excluída.");
  }
}

export interface AttachmentInfo {
  /** Número da parte MIME (ex.: "2", "1.3"); identifica o anexo no download. */
  part: string;
  filename: string;
  contentType: string;
  size: number | null;
}

export interface ReadMessage {
  uid: number;
  uidValidity: string;
  subject: string;
  from: Address | null;
  to: Address[];
  cc: Address[];
  replyTo: Address[];
  date: string | null;
  seen: boolean;
  flagged: boolean;
  /** Texto puro; vazio quando a mensagem tem HTML (o corpo HTML vem pela rota própria). */
  text: string;
  /** Tem corpo HTML (servido limpo por GET .../messages/:uid/body). */
  hasHtml: boolean;
  blockedImages: number;
  attachments: AttachmentInfo[];
  /** Mensagem grande demais para exibir; só os anexos ficam disponíveis. */
  tooLarge: boolean;
}

export interface MessageRef {
  folder: string;
  uid: number;
  uidValidity: string;
}

/** Abre a pasta (com trava) e confere que o UIDVALIDITY ainda é o que o cliente conhece. */
export async function withFolder<T>(client: ImapFlow, ref: MessageRef, readOnly: boolean, fn: () => Promise<T>): Promise<T> {
  const lock = await client.getMailboxLock(ref.folder, { readOnly });
  try {
    const mailbox = client.mailbox;
    if (!mailbox) throw new MailError("falha_servidor", "Não foi possível abrir a pasta.");
    if (String(mailbox.uidValidity) !== ref.uidValidity) throw new FolderChangedError();
    return await fn();
  } finally {
    lock.release();
  }
}

/** Lista os anexos a partir da estrutura (mesma regra de "tem anexo" da lista). */
export function collectAttachments(node: MessageStructureObject, out: AttachmentInfo[] = []): AttachmentInfo[] {
  if (node.childNodes && node.childNodes.length > 0) {
    for (const child of node.childNodes) collectAttachments(child, out);
    return out;
  }
  const disposition = node.disposition?.toLowerCase();
  const filename = node.dispositionParameters?.filename ?? node.parameters?.name;
  const type = node.type?.toLowerCase() ?? "application/octet-stream";
  const isAttachment =
    disposition === "attachment" || (Boolean(filename) && disposition !== "inline" && !type.startsWith("text/"));
  if (isAttachment && node.part) {
    out.push({ part: node.part, filename: safeFilename(filename ?? ""), contentType: type, size: node.size ?? null });
  }
  return out;
}

/** Nome de arquivo seguro para mostrar e para o Content-Disposition. */
export function safeFilename(name: string): string {
  const cleaned = name
    .normalize("NFC")
    // eslint-disable-next-line no-control-regex -- remover caracteres de controle é o objetivo
    .replace(/[\u0000-\u001f\u007f"\\/:*?<>|]+/g, "_")
    .replace(/^[.\s]+|[.\s]+$/g, "")
    .slice(0, 150);
  return cleaned || "anexo";
}

function addresses(value: unknown): Address[] {
  const list = (Array.isArray(value) ? value : value ? [value] : []) as AddressObject[];
  return list.flatMap((a) => a.value ?? []).map((v) => ({ name: v.name ?? "", address: v.address ?? "" }));
}

/** Data em ISO, ou null se ausente/inválida (Date inválida em toISOString lança RangeError). */
export function isoDate(value: unknown): string | null {
  if (value === undefined || value === null || value === "") return null;
  const d = value instanceof Date ? value : new Date(value as string);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
}

export interface ParsedMessage {
  subject: string;
  from: Address | null;
  to: Address[];
  cc: Address[];
  replyTo: Address[];
  date: string | null;
  text: string;
  /** HTML cru (ainda não limpo), com os cid: originais. */
  html: string | null;
  /** Imagens embutidas por Content-ID (minúsculo, sem < >), já como data: URI. */
  inlineImages: Map<string, string>;
}

/**
 * Analisa a mensagem crua em fluxo: o conteúdo dos anexos é descartado à medida que passa (só imagens
 * embutidas pequenas viram data: URI); o texto e o HTML ficam. Corrige charset ausente antes.
 */
export async function parseMessage(source: Buffer, timeoutMs = PARSE_TIMEOUT_MS): Promise<ParsedMessage> {
  const fixed = await fixMissingCharsets(source);
  const parser = new MailParser({ skipHtmlToText: false, skipTextToHtml: true, skipTextLinks: true, skipImageLinks: true });
  const inlineImages = new Map<string, string>();
  let inlineTotal = 0;
  let headers: Map<string, unknown> = new Map();
  let html: string | null = null;
  let text = "";

  let rawDate: string | null = null;
  parser.on("headers", (h: Map<string, unknown>) => {
    headers = h;
  });
  // O mailparser troca Date ausente/inválida pela hora atual; a data vem da linha crua para mostrar "sem data".
  parser.on("headerLines", (lines: ReadonlyArray<{ key: string; line: string }>) => {
    const line = lines.find((l) => l.key === "date")?.line;
    rawDate = line ? line.replace(/^date:\s*/i, "").replace(/\s+/g, " ").trim() : null;
  });
  let timer: NodeJS.Timeout | undefined;
  const done = new Promise<void>((resolve, reject) => {
    parser.on("error", reject);
    parser.on("end", () => resolve());
    // Mensagem malformada que trave o analisador não segura a conexão para sempre.
    timer = setTimeout(() => {
      parser.destroy();
      reject(new MailError("falha_leitura", "Não foi possível ler este e-mail (tempo esgotado ao analisar)."));
    }, timeoutMs);
  });
  parser.on("data", (data: AttachmentStream | MessageText) => {
    if (data.type === "text") {
      html = typeof data.html === "string" ? data.html : null;
      text = data.text ?? "";
      return;
    }
    const type = data.contentType.toLowerCase();
    const keep = Boolean(data.cid) && INLINE_IMAGE_TYPES.has(type);
    const chunks: Buffer[] = [];
    let size = 0;
    data.content.on("data", (chunk: Buffer) => {
      size += chunk.length;
      if (keep && size <= MAX_INLINE_IMAGE_BYTES && inlineTotal + size <= MAX_INLINE_TOTAL_BYTES) chunks.push(chunk);
    });
    data.content.on("error", (err: Error) => {
      data.release?.();
      parser.emit("error", err);
    });
    data.content.on("end", () => {
      if (keep && size <= MAX_INLINE_IMAGE_BYTES && inlineTotal + size <= MAX_INLINE_TOTAL_BYTES) {
        inlineTotal += size;
        inlineImages.set(data.cid!.toLowerCase(), `data:${type};base64,${Buffer.concat(chunks).toString("base64")}`);
      }
      data.release?.();
    });
  });
  parser.end(fixed);
  try {
    await done;
  } finally {
    clearTimeout(timer);
  }

  const subject = headers.get("subject");
  return {
    subject: typeof subject === "string" ? subject : "",
    from: addresses(headers.get("from"))[0] ?? null,
    to: addresses(headers.get("to")),
    cc: addresses(headers.get("cc")),
    replyTo: addresses(headers.get("reply-to")),
    date: isoDate(rawDate),
    text,
    html,
    inlineImages,
  };
}

/** HTML limpo de uma mensagem já analisada. */
export function cleanHtml(parsed: ParsedMessage, allowRemoteImages: boolean) {
  return parsed.html === null
    ? null
    : sanitizeEmailHtml(parsed.html, { allowRemoteImages, inlineImages: parsed.inlineImages });
}

interface Loaded {
  meta: FetchMessageObject;
  attachments: AttachmentInfo[];
  /** null quando a mensagem é grande demais para analisar. */
  parsed: ParsedMessage | null;
}

/** Busca estrutura e, se couber no limite, o conteúdo (com BODY.PEEK: não marca como lida). */
/** Cache das mensagens analisadas: onde guardar e a chave (conta + pasta + UIDVALIDITY + UID). */
export interface CacheSlot {
  cache: ParsedCache;
  key: string;
}

export async function loadMessage(client: ImapFlow, ref: MessageRef, slot?: CacheSlot): Promise<Loaded> {
  const meta = await client.fetchOne(
    String(ref.uid),
    { uid: true, size: true, flags: true, bodyStructure: true, envelope: true },
    { uid: true },
  );
  if (!meta) throw new MessageNotFoundError();
  const attachments = meta.bodyStructure ? collectAttachments(meta.bodyStructure) : [];
  if ((meta.size ?? 0) > MAX_MESSAGE_BYTES) return { meta, attachments, parsed: null };
  const cached = slot?.cache.get(slot.key);
  if (cached) return { meta, attachments, parsed: cached };
  const full = await client.fetchOne(String(ref.uid), { uid: true, source: true }, { uid: true });
  if (!full || !full.source) throw new MessageNotFoundError();
  const parsed = await parseMessage(full.source);
  slot?.cache.set(slot.key, parsed);
  return { meta, attachments, parsed };
}

/**
 * Lê os dados da mensagem (sem o HTML, que vem pela rota do corpo). Não marca como lida: a tela faz isso
 * com um POST, assim um GET não altera nada no servidor.
 */
export async function readMessage(client: ImapFlow, ref: MessageRef, slot?: CacheSlot): Promise<ReadMessage> {
  return withFolder(client, ref, true, async () => {
    const { meta, attachments, parsed } = await loadMessage(client, ref, slot);
    const base = {
      uid: meta.uid,
      uidValidity: ref.uidValidity,
      seen: meta.flags?.has("\\Seen") ?? false,
      flagged: meta.flags?.has("\\Flagged") ?? false,
      attachments,
    };
    if (!parsed) {
      const from = meta.envelope?.from?.[0];
      return {
        ...base,
        subject: meta.envelope?.subject ?? "",
        from: from ? { name: from.name ?? "", address: from.address ?? "" } : null,
        to: [],
        cc: [],
        replyTo: [],
        date: isoDate(meta.envelope?.date),
        text: "",
        hasHtml: false,
        blockedImages: 0,
        tooLarge: true,
      };
    }
    const cleaned = cleanHtml(parsed, false);
    return {
      ...base,
      subject: parsed.subject,
      from: parsed.from,
      to: parsed.to,
      cc: parsed.cc,
      replyTo: parsed.replyTo,
      date: parsed.date,
      // Com HTML, o texto não vai junto (a tela mostra o HTML pela rota do corpo).
      text: cleaned ? "" : parsed.text,
      hasHtml: cleaned !== null,
      blockedImages: cleaned?.blockedImages ?? 0,
      tooLarge: false,
    };
  });
}

/** HTML limpo do corpo, para a rota que o serve dentro do iframe. */
export async function readMessageBody(
  client: ImapFlow,
  ref: MessageRef,
  allowRemoteImages: boolean,
  slot?: CacheSlot,
): Promise<string> {
  return withFolder(client, ref, true, async () => {
    const { parsed } = await loadMessage(client, ref, slot);
    return bodyHtml(parsed, allowRemoteImages);
  });
}

/** HTML limpo do corpo; erro se a mensagem não tem HTML (ou é grande demais). */
export function bodyHtml(parsed: ParsedMessage | null, allowRemoteImages: boolean): string {
  const cleaned = parsed ? cleanHtml(parsed, allowRemoteImages) : null;
  if (!cleaned) throw new MailError("sem_html", "Este e-mail não tem conteúdo HTML.");
  return cleaned.html;
}

export interface FlagChange {
  seen?: boolean;
  flagged?: boolean;
}

export async function setFlags(client: ImapFlow, ref: MessageRef, change: FlagChange): Promise<void> {
  await withFolder(client, ref, false, async () => {
    const exists = await client.fetchOne(String(ref.uid), { uid: true }, { uid: true });
    if (!exists) throw new MessageNotFoundError();
    const add: string[] = [];
    const remove: string[] = [];
    if (change.seen !== undefined) (change.seen ? add : remove).push("\\Seen");
    if (change.flagged !== undefined) (change.flagged ? add : remove).push("\\Flagged");
    if (add.length) await client.messageFlagsAdd(String(ref.uid), add, { uid: true });
    if (remove.length) await client.messageFlagsRemove(String(ref.uid), remove, { uid: true });
  });
}

const TRASH_NAMES = /^(trash|lixeira|lixo|deleted|deleted items|deleted messages|itens exclu[ií]dos)$/i;

/** Pasta Lixeira: pelo atributo especial (\Trash) ou, sem ele, pelo nome. */
export async function findTrash(client: ImapFlow): Promise<string | null> {
  const list = await client.list();
  const bySpecial = list.find((f) => f.specialUse === "\\Trash");
  if (bySpecial) return bySpecial.path;
  const byName = list.find((f) => TRASH_NAMES.test(f.name) && !f.flags.has("\\Noselect"));
  return byName?.path ?? null;
}

export type DeleteResult =
  | { result: "movida"; trash: string }
  /** Sem MOVE nem UIDPLUS: copiada para a Lixeira e marcada \Deleted, sem EXPUNGE (o original some na próxima limpeza). */
  | { result: "copiada"; trash: string }
  | { result: "excluida" };

export class DeleteNotSupportedError extends MailError {
  constructor() {
    super(
      "exclusao_nao_suportada",
      "Este servidor não permite excluir só uma mensagem com segurança (falta a extensão UIDPLUS). " +
        "Exclua pelo webmail do provedor ou crie uma pasta Lixeira.",
    );
  }
}

export class ConfirmPermanentDeleteError extends MailError {
  constructor() {
    super(
      "confirmar_exclusao",
      "Não há Lixeira (ou a mensagem já está nela): a exclusão será definitiva. Confirme para continuar.",
    );
  }
}

/** Move para a Lixeira; sem Lixeira (ou já nela), exclui de vez, mas só com `permanent`. */
export async function deleteMessage(client: ImapFlow, ref: MessageRef, permanent: boolean): Promise<DeleteResult> {
  const trash = await findTrash(client);
  return withFolder(client, ref, false, async () => {
    const exists = await client.fetchOne(String(ref.uid), { uid: true }, { uid: true });
    if (!exists) throw new MessageNotFoundError();
    // Sem UIDPLUS, o imapflow apagaria com EXPUNGE geral, levando junto toda mensagem da pasta que já
    // estivesse marcada \Deleted por outro cliente. Por isso: MOVE (atômico) ou UIDPLUS (UID EXPUNGE só desta);
    // sem nenhum dos dois, só copia e marca, sem EXPUNGE; exclusão definitiva é recusada.
    const caps = client.capabilities;
    const hasMove = caps.has("MOVE");
    const hasUidPlus = caps.has("UIDPLUS");
    if (trash && trash !== ref.folder) {
      if (!hasMove && !hasUidPlus) {
        const copied = await client.messageCopy(String(ref.uid), trash, { uid: true });
        if (!copied) throw new MailError("falha_servidor", "O servidor não conseguiu copiar a mensagem para a Lixeira.");
        await client.messageFlagsAdd(String(ref.uid), ["\\Deleted"], { uid: true });
        return { result: "copiada", trash };
      }
      const moved = await client.messageMove(String(ref.uid), trash, { uid: true });
      if (!moved) throw new MailError("falha_servidor", "O servidor não conseguiu mover a mensagem para a Lixeira.");
      return { result: "movida", trash };
    }
    if (!hasUidPlus) throw new DeleteNotSupportedError();
    if (!permanent) throw new ConfirmPermanentDeleteError();
    const deleted = await client.messageDelete(String(ref.uid), { uid: true });
    if (!deleted) throw new MailError("falha_servidor", "O servidor não conseguiu excluir a mensagem.");
    return { result: "excluida" };
  });
}

export class AttachmentTooLargeError extends MailError {
  constructor() {
    super("anexo_grande", "Anexo grande demais para baixar por aqui.");
  }
}

export interface DownloadedAttachment {
  filename: string;
  content: Buffer;
}

/** Baixa um anexo (só partes que a estrutura lista como anexo), lendo no máximo MAX_ATTACHMENT_BYTES. */
export async function downloadAttachment(client: ImapFlow, ref: MessageRef, part: string): Promise<DownloadedAttachment> {
  return withFolder(client, ref, true, async () => {
    const meta = await client.fetchOne(String(ref.uid), { uid: true, bodyStructure: true }, { uid: true });
    if (!meta) throw new MessageNotFoundError();
    const info = (meta.bodyStructure ? collectAttachments(meta.bodyStructure) : []).find((a) => a.part === part);
    if (!info) throw new MailError("anexo_nao_encontrado", "Anexo não encontrado.");
    if (info.size !== null && info.size > MAX_ATTACHMENT_BYTES * 1.4) throw new AttachmentTooLargeError();
    const download = await client.download(String(ref.uid), part, { uid: true, decodeText: false, maxBytes: MAX_ATTACHMENT_BYTES + 1 });
    if (!download.content) throw new MailError("anexo_nao_encontrado", "Anexo não encontrado.");
    const chunks: Buffer[] = [];
    let size = 0;
    for await (const chunk of download.content) {
      size += (chunk as Buffer).length;
      if (size > MAX_ATTACHMENT_BYTES) {
        download.content.destroy();
        throw new AttachmentTooLargeError();
      }
      chunks.push(chunk as Buffer);
    }
    return { filename: info.filename, content: Buffer.concat(chunks) };
  });
}
