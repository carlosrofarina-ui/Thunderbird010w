import type { ImapFlow, MessageStructureObject } from "imapflow";
import { simpleParser, type AddressObject } from "mailparser";
import { fixMissingCharsets } from "./charset.js";
import { FolderChangedError, MailError, type Address } from "./client.js";
import { sanitizeEmailHtml } from "./sanitize.js";

/** Maior mensagem analisada inteira para leitura; acima disso só a lista de anexos aparece. */
export const MAX_MESSAGE_BYTES = 25 * 1024 * 1024;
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
  /** Texto puro (sempre presente; vazio se não houver). */
  text: string;
  /** HTML já limpo, ou null quando a mensagem é só texto. */
  html: string | null;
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
async function withFolder<T>(client: ImapFlow, ref: MessageRef, readOnly: boolean, fn: () => Promise<T>): Promise<T> {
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

function addresses(value: AddressObject | AddressObject[] | undefined): Address[] {
  const list = Array.isArray(value) ? value : value ? [value] : [];
  return list.flatMap((a) => a.value).map((v) => ({ name: v.name ?? "", address: v.address ?? "" }));
}

async function inlineImages(attachments: { contentId?: string; contentType: string; content: Buffer; size: number }[]) {
  const map = new Map<string, string>();
  let total = 0;
  for (const a of attachments) {
    if (!a.contentId || !INLINE_IMAGE_TYPES.has(a.contentType.toLowerCase())) continue;
    if (a.size > MAX_INLINE_IMAGE_BYTES || total + a.size > MAX_INLINE_TOTAL_BYTES) continue;
    total += a.size;
    const id = a.contentId.replace(/^<|>$/g, "").toLowerCase();
    map.set(id, `data:${a.contentType.toLowerCase()};base64,${a.content.toString("base64")}`);
  }
  return map;
}

/** Analisa a mensagem crua: charset, HTML limpo, imagens embutidas. */
export async function parseMessage(source: Buffer, allowRemoteImages: boolean) {
  const parsed = await simpleParser(await fixMissingCharsets(source), {
    skipHtmlToText: false,
    skipTextToHtml: true,
    skipTextLinks: true,
    skipImageLinks: true,
  });
  const html = typeof parsed.html === "string" ? parsed.html : null;
  const cleaned = html
    ? sanitizeEmailHtml(html, { allowRemoteImages, inlineImages: await inlineImages(parsed.attachments) })
    : null;
  return {
    subject: parsed.subject ?? "",
    from: addresses(parsed.from)[0] ?? null,
    to: addresses(parsed.to),
    cc: addresses(parsed.cc),
    replyTo: addresses(parsed.replyTo),
    date: parsed.date ? parsed.date.toISOString() : null,
    text: parsed.text ?? "",
    html: cleaned?.html ?? null,
    blockedImages: cleaned?.blockedImages ?? 0,
  };
}

/** Lê uma mensagem e marca como lida. */
export async function readMessage(client: ImapFlow, ref: MessageRef, allowRemoteImages: boolean): Promise<ReadMessage> {
  return withFolder(client, ref, false, async () => {
    const meta = await client.fetchOne(String(ref.uid), { uid: true, size: true, flags: true, bodyStructure: true, envelope: true }, { uid: true });
    if (!meta) throw new MessageNotFoundError();
    const attachments = meta.bodyStructure ? collectAttachments(meta.bodyStructure) : [];
    const base = {
      uid: meta.uid,
      uidValidity: ref.uidValidity,
      flagged: meta.flags?.has("\\Flagged") ?? false,
      attachments,
    };
    if ((meta.size ?? 0) > MAX_MESSAGE_BYTES) {
      const from = meta.envelope?.from?.[0];
      return {
        ...base,
        subject: meta.envelope?.subject ?? "",
        from: from ? { name: from.name ?? "", address: from.address ?? "" } : null,
        to: [],
        cc: [],
        replyTo: [],
        date: meta.envelope?.date ? new Date(meta.envelope.date).toISOString() : null,
        seen: meta.flags?.has("\\Seen") ?? false,
        text: "",
        html: null,
        blockedImages: 0,
        tooLarge: true,
      };
    }
    // BODY.PEEK (o imapflow usa PEEK para `source`): a marcação de lida é explícita, logo abaixo.
    const full = await client.fetchOne(String(ref.uid), { uid: true, source: true }, { uid: true });
    if (!full || !full.source) throw new MessageNotFoundError();
    const parsed = await parseMessage(full.source, allowRemoteImages);
    if (!meta.flags?.has("\\Seen")) await client.messageFlagsAdd(String(ref.uid), ["\\Seen"], { uid: true });
    return { ...base, ...parsed, seen: true, tooLarge: false };
  });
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

export type DeleteResult = { result: "movida"; trash: string } | { result: "excluida" };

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
    if (trash && trash !== ref.folder) {
      const moved = await client.messageMove(String(ref.uid), trash, { uid: true });
      if (!moved) throw new MailError("falha_servidor", "O servidor não conseguiu mover a mensagem para a Lixeira.");
      return { result: "movida", trash };
    }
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
