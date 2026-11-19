import type { ImapFlow } from "imapflow";
import nodemailer from "nodemailer";
import addressparser from "nodemailer/lib/addressparser/index.js";
import MailComposer from "nodemailer/lib/mail-composer/index.js";
import type Mail from "nodemailer/lib/mailer/index.js";
import type { MailAccountSecret } from "./accounts.js";
import { MailError, toMailError, type Address, type MailOptions } from "./client.js";
import { resolveMailHost } from "./hosts.js";
import {
  collectAttachments,
  MAX_MESSAGE_BYTES,
  MessageNotFoundError,
  parseMessage,
  type MessageRef,
  type ParsedMessage,
} from "./read.js";

/**
 * Escrita e envio (W5): nova mensagem, responder, responder a todos, encaminhar e rascunhos.
 * O corpo é sempre texto digitado pelo usuário; o HTML é gerado a partir dele, escapado (nunca HTML cru).
 */

export type ComposeMode = "new" | "reply" | "replyAll" | "forward";
const MODES = new Set<ComposeMode>(["new", "reply", "replyAll", "forward"]);

export const MAX_RECIPIENTS = 100;
export const MAX_SUBJECT = 998;
export const MAX_TEXT = 500_000;
/** Soma dos anexos de uma mensagem (enviados + encaminhados). */
export const MAX_TOTAL_ATTACHMENTS = 20 * 1024 * 1024;
export const MAX_UPLOADS_PER_MESSAGE = 20;

const EMAIL_RE = /^[^\s@<>()[\]\\,;:"]+@[^\s@<>()[\]\\,;:"]+\.[^\s@<>()[\]\\,;:"]+$/;

/** Lista de destinatários ("Nome <a@b>, c@d"); null se algum endereço for inválido. */
export function parseRecipients(raw: string): Address[] | null {
  if (/[\r\n\0]/.test(raw)) return null;
  const trimmed = raw.trim();
  if (!trimmed) return [];
  const parsed = addressparser(trimmed, { flatten: true });
  const out: Address[] = [];
  for (const a of parsed) {
    const address = (a.address ?? "").trim();
    if (!address || !EMAIL_RE.test(address) || address.length > 254) return null;
    out.push({ name: (a.name ?? "").trim().slice(0, 200), address });
  }
  return out;
}

export function escapeHtml(text: string): string {
  return text.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
}

/**
 * HTML a partir do texto: tudo escapado; linhas citadas ("> ...") viram blockquote; quebras de linha viram <br>.
 * Nada do que o usuário digita é interpretado como HTML.
 */
export function textToHtml(text: string): string {
  const lines = text.replace(/\r\n?/g, "\n").split("\n");
  const parts: string[] = [];
  let quoted: string[] = [];
  const flushQuote = () => {
    if (quoted.length === 0) return;
    const inner = textToHtml(quoted.join("\n"));
    parts.push(`<blockquote style="margin:0 0 0 .8ex;border-left:2px solid #ccc;padding-left:1ex">${inner}</blockquote>`);
    quoted = [];
  };
  let plain: string[] = [];
  const flushPlain = () => {
    if (plain.length === 0) return;
    parts.push(plain.map((l) => escapeHtml(l)).join("<br>"));
    plain = [];
  };
  for (const line of lines) {
    const m = /^> ?(.*)$/.exec(line);
    if (m) {
      flushPlain();
      quoted.push(m[1]);
    } else {
      flushQuote();
      plain.push(line);
    }
  }
  flushPlain();
  flushQuote();
  return parts.join("<br>");
}

export function htmlDocument(text: string): string {
  return (
    '<!doctype html><html><head><meta charset="utf-8"></head>' +
    `<body><div style="font-family:system-ui,sans-serif;font-size:14px">${textToHtml(text)}</div></body></html>`
  );
}

export function replySubject(subject: string): string {
  return /^\s*(re|res|resp)\s*:/i.test(subject) ? subject : `Re: ${subject}`;
}

export function forwardSubject(subject: string): string {
  return /^\s*(fwd?|enc)\s*:/i.test(subject) ? subject : `Fwd: ${subject}`;
}

function formatAddress(a: Address): string {
  return a.name ? `${a.name} <${a.address}>` : a.address;
}

function formatDate(iso: string | null): string {
  if (!iso) return "data desconhecida";
  return new Date(iso).toLocaleString("pt-BR", { timeZone: "America/Sao_Paulo" });
}

/** Texto da mensagem original para citar (HTML sem texto vira texto simples, sem tags). */
export function originalText(parsed: ParsedMessage): string {
  if (parsed.text.trim()) return parsed.text;
  if (!parsed.html) return "";
  return parsed.html
    .replace(/<(script|style)[\s\S]*?<\/\1>/gi, "")
    .replace(/<br\s*\/?>|<\/p>|<\/div>/gi, "\n")
    .replace(/<[^>]+>/g, "")
    .replace(/&nbsp;/g, " ")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/&amp;/g, "&")
    .replace(/\n{3,}/g, "\n\n")
    .trim();
}

export interface ComposeDraft {
  to: Address[];
  cc: Address[];
  subject: string;
  text: string;
  attachments: { part: string; filename: string; size: number | null }[];
}

const same = (a: string, b: string) => a.trim().toLowerCase() === b.trim().toLowerCase();

/** Preenche a tela de escrita a partir da original (destinatários, assunto e citação). */
export function prepareFromOriginal(
  mode: Exclude<ComposeMode, "new">,
  original: ParsedMessage,
  ownEmail: string,
  attachments: ComposeDraft["attachments"],
): ComposeDraft {
  const quote = originalText(original);
  if (mode === "forward") {
    const header = [
      "",
      "",
      "---------- Mensagem encaminhada ----------",
      `De: ${original.from ? formatAddress(original.from) : ""}`,
      `Data: ${formatDate(original.date)}`,
      `Assunto: ${original.subject}`,
      `Para: ${original.to.map(formatAddress).join(", ")}`,
      ...(original.cc.length ? [`Cc: ${original.cc.map(formatAddress).join(", ")}`] : []),
      "",
    ];
    return { to: [], cc: [], subject: forwardSubject(original.subject), text: [...header, quote].join("\n"), attachments };
  }
  // Original enviada por mim (ex.: aberta em Enviados): a resposta vai para quem a recebeu, não para mim.
  const fromMe = original.from !== null && same(original.from.address, ownEmail);
  const replyTarget = fromMe
    ? original.to
    : original.replyTo.length > 0
      ? original.replyTo
      : original.from
        ? [original.from]
        : [];
  const seen = new Set<string>(fromMe ? [] : [ownEmail.toLowerCase()]);
  const uniq = (list: Address[]) =>
    list.filter((a) => {
      const k = a.address.toLowerCase();
      if (!k || seen.has(k)) return false;
      seen.add(k);
      return true;
    });
  let to = uniq(replyTarget);
  let cc: Address[] = [];
  if (mode === "replyAll") {
    if (fromMe) seen.add(ownEmail.toLowerCase());
    to = [...to, ...uniq(original.to)];
    cc = uniq(original.cc);
  }
  const intro = `Em ${formatDate(original.date)}, ${original.from ? formatAddress(original.from) : "alguém"} escreveu:`;
  const quoted = quote
    .replace(/\r\n?/g, "\n")
    .split("\n")
    .map((l) => `> ${l}`)
    .join("\n");
  return { to, cc, subject: replySubject(original.subject), text: `\n\n${intro}\n${quoted}`, attachments: [] };
}

// ---------- Dados enviados pela tela ----------

export interface ComposeInput {
  mode: ComposeMode;
  to: Address[];
  cc: Address[];
  bcc: Address[];
  subject: string;
  text: string;
  /** Mensagem original (responder/encaminhar). */
  original?: MessageRef;
  /** IDs de anexos enviados antes por /api/uploads. */
  uploads: string[];
  /** Encaminhar: incluir os anexos da original. */
  forwardAttachments: boolean;
  /** Rascunho anterior a substituir/apagar. */
  draft?: MessageRef;
  /** Identificador da composição (gerado pela tela): repetir o envio não envia de novo. */
  clientId?: string;
}

export const CLIENT_ID_RE = /^[A-Za-z0-9-]{16,64}$/;

export type ParseResult<T> = { ok: true; value: T } | { ok: false; field: string };

function parseRef(value: unknown): MessageRef | null | "invalid" {
  if (value === undefined || value === null) return null;
  if (typeof value !== "object") return "invalid";
  const v = value as Record<string, unknown>;
  const uid = Number(v.uid);
  if (!Number.isInteger(uid) || uid < 1 || uid > 0xffffffff) return "invalid";
  if (typeof v.folder !== "string" || !v.folder || v.folder.length > 512 || /[\r\n\0]/.test(v.folder)) return "invalid";
  if (typeof v.uidValidity !== "string" || !/^\d{1,20}$/.test(v.uidValidity)) return "invalid";
  return { folder: v.folder, uid, uidValidity: v.uidValidity };
}

export function validateComposeInput(body: unknown, forSend: boolean): ParseResult<ComposeInput> {
  if (!body || typeof body !== "object") return { ok: false, field: "body" };
  const b = body as Record<string, unknown>;
  const mode = (b.mode ?? "new") as ComposeMode;
  if (!MODES.has(mode)) return { ok: false, field: "mode" };
  const lists: Record<"to" | "cc" | "bcc", Address[]> = { to: [], cc: [], bcc: [] };
  for (const key of ["to", "cc", "bcc"] as const) {
    const raw = b[key] ?? "";
    if (typeof raw !== "string" || raw.length > 20_000) return { ok: false, field: key };
    const parsed = parseRecipients(raw);
    if (!parsed) return { ok: false, field: key };
    lists[key] = parsed;
  }
  const count = lists.to.length + lists.cc.length + lists.bcc.length;
  if (count > MAX_RECIPIENTS) return { ok: false, field: "recipients_limit" };
  if (forSend && count === 0) return { ok: false, field: "recipients" };
  const subject = b.subject ?? "";
  if (typeof subject !== "string" || subject.length > MAX_SUBJECT || /[\r\n\0]/.test(subject)) {
    return { ok: false, field: "subject" };
  }
  const text = b.text ?? "";
  if (typeof text !== "string" || text.length > MAX_TEXT || text.includes("\0")) return { ok: false, field: "text" };
  const uploads = b.uploads ?? [];
  if (
    !Array.isArray(uploads) ||
    uploads.length > MAX_UPLOADS_PER_MESSAGE ||
    !uploads.every((u) => typeof u === "string" && /^[a-f0-9]{32}$/.test(u))
  ) {
    return { ok: false, field: "uploads" };
  }
  const original = parseRef(b.original);
  if (original === "invalid") return { ok: false, field: "original" };
  if (mode !== "new" && !original) return { ok: false, field: "original" };
  const draft = parseRef(b.draft);
  if (draft === "invalid") return { ok: false, field: "draft" };
  const clientId = b.clientId;
  if (clientId !== undefined && (typeof clientId !== "string" || !CLIENT_ID_RE.test(clientId))) {
    return { ok: false, field: "clientId" };
  }
  if (b.forwardAttachments !== undefined && typeof b.forwardAttachments !== "boolean") {
    return { ok: false, field: "forwardAttachments" };
  }
  return {
    ok: true,
    value: {
      mode,
      ...lists,
      subject,
      text,
      uploads: [...new Set(uploads as string[])],
      clientId: clientId as string | undefined,
      forwardAttachments: mode === "forward" && b.forwardAttachments === true,
      original: original ?? undefined,
      draft: draft ?? undefined,
    },
  };
}

// ---------- IMAP: original, pastas especiais ----------

export interface OriginalInfo {
  parsed: ParsedMessage;
  messageId: string | null;
  references: string[];
  attachments: { part: string; filename: string; contentType: string; size: number | null }[];
}

async function withFolder<T>(client: ImapFlow, ref: MessageRef, readOnly: boolean, fn: () => Promise<T>): Promise<T> {
  const lock = await client.getMailboxLock(ref.folder, { readOnly });
  try {
    if (String(client.mailbox && client.mailbox.uidValidity) !== ref.uidValidity) {
      throw new MailError("pasta_mudou", "A pasta mudou no servidor. A lista foi recarregada.");
    }
    return await fn();
  } finally {
    lock.release();
  }
}

/** IDs de mensagem de um cabeçalho References / In-Reply-To. */
export function messageIds(value: string): string[] {
  return value.match(/<[^<>\s]+>/g) ?? [];
}

export async function loadOriginal(client: ImapFlow, ref: MessageRef): Promise<OriginalInfo> {
  return withFolder(client, ref, true, async () => {
    const meta = await client.fetchOne(
      String(ref.uid),
      { uid: true, size: true, envelope: true, bodyStructure: true, headers: ["references"] },
      { uid: true },
    );
    if (!meta) throw new MessageNotFoundError();
    if ((meta.size ?? 0) > MAX_MESSAGE_BYTES) {
      throw new MailError("original_grande", "A mensagem original é grande demais para responder ou encaminhar por aqui.");
    }
    const full = await client.fetchOne(String(ref.uid), { uid: true, source: true }, { uid: true });
    if (!full || !full.source) throw new MessageNotFoundError();
    const parsed = await parseMessage(full.source);
    const refsHeader = meta.headers ? meta.headers.toString("utf8").replace(/^references:\s*/i, "") : "";
    const messageId = meta.envelope?.messageId ?? null;
    return {
      parsed,
      messageId: messageId && /^<[^<>\s]+>$/.test(messageId) ? messageId : null,
      references: messageIds(refsHeader).slice(-30),
      attachments: meta.bodyStructure ? collectAttachments(meta.bodyStructure) : [],
    };
  });
}

const SENT_NAMES = /^(sent|sent items|sent messages|sent mail|enviados|enviadas|itens enviados|mensagens enviadas)$/i;
const DRAFT_NAMES = /^(drafts|draft|rascunhos|rascunho)$/i;

/** Pasta especial (\Sent / \Drafts) pelo atributo ou pelo nome; se não existir, cria com o nome padrão. */
export async function findOrCreateSpecial(client: ImapFlow, kind: "\\Sent" | "\\Drafts"): Promise<string> {
  const list = await client.list();
  const bySpecial = list.find((f) => f.specialUse === kind);
  if (bySpecial) return bySpecial.path;
  const re = kind === "\\Sent" ? SENT_NAMES : DRAFT_NAMES;
  const byName = list.find((f) => re.test(f.name) && !f.flags.has("\\Noselect"));
  if (byName) return byName.path;
  const name = kind === "\\Sent" ? "Sent" : "Drafts";
  await client.mailboxCreate(name);
  return name;
}

/**
 * Servidores que já guardam em Enviados tudo o que passa pelo SMTP deles (Gmail; Outlook.com/Microsoft 365):
 * não acrescentar outra cópia.
 */
const SAVES_SENT_HOSTS = new Set([
  "imap.gmail.com",
  "smtp.gmail.com",
  "outlook.office365.com",
  "smtp.office365.com",
  "smtp-mail.outlook.com",
]);

export function serverSavesSent(account: Pick<MailAccountSecret, "imap" | "smtp">): boolean {
  const hosts = [account.imap.host, account.smtp.host].map((h) => h.toLowerCase());
  return hosts.some((h) => SAVES_SENT_HOSTS.has(h) || h.endsWith(".googlemail.com"));
}

/** UIDs (não marcados \Deleted) com este Message-ID na pasta já aberta. */
async function uidsByMessageId(client: ImapFlow, messageId: string): Promise<number[]> {
  const found = await client.search({ header: { "message-id": messageId }, deleted: false }, { uid: true });
  return Array.isArray(found) ? found : [];
}

/**
 * Remove um rascunho antigo. Só apaga se a referência estiver na pasta Rascunhos E a mensagem tiver a flag
 * \Draft: a referência vem da tela, então não pode servir para apagar outra mensagem qualquer.
 * Sem UIDPLUS só marca \Deleted (sem EXPUNGE geral).
 */
export async function removeDraft(client: ImapFlow, ref: MessageRef): Promise<boolean> {
  const drafts = await findOrCreateSpecial(client, "\\Drafts");
  if (ref.folder !== drafts) return false;
  return withFolder(client, ref, false, async () => {
    const msg = await client.fetchOne(String(ref.uid), { uid: true, flags: true }, { uid: true });
    if (!msg || !msg.flags?.has("\\Draft")) return false;
    if (client.capabilities.has("UIDPLUS")) await client.messageDelete(String(ref.uid), { uid: true });
    else await client.messageFlagsAdd(String(ref.uid), ["\\Deleted"], { uid: true });
    return true;
  });
}

// ---------- Montagem e envio ----------

export interface OutgoingAttachment {
  filename: string;
  contentType: string;
  /** Arquivo temporário (upload) ou conteúdo já em memória (encaminhado). */
  path?: string;
  content?: Buffer;
}

export interface BuiltMessage {
  /** Para o SMTP (sem Bcc). */
  raw: Buffer;
  /** Cópia para Enviados/Rascunhos (com Bcc, para o remetente saber quem recebeu). */
  rawWithBcc: Buffer;
  messageId: string;
  envelope: { from: string; to: string[] };
}

export function buildMailOptions(
  account: Pick<MailAccountSecret, "email" | "label">,
  input: Pick<ComposeInput, "to" | "cc" | "bcc" | "subject" | "text">,
  extra: {
    inReplyTo?: string | null;
    references?: string[];
    attachments?: OutgoingAttachment[];
    date?: Date;
    messageId?: string;
  },
): Mail.Options {
  const toNodemailer = (list: Address[]) => list.map((a) => ({ name: a.name, address: a.address }));
  return {
    from: { name: account.label, address: account.email },
    to: toNodemailer(input.to),
    cc: toNodemailer(input.cc),
    bcc: toNodemailer(input.bcc),
    subject: input.subject,
    text: input.text,
    html: htmlDocument(input.text),
    date: extra.date ?? new Date(),
    messageId: extra.messageId,
    inReplyTo: extra.inReplyTo ?? undefined,
    references: extra.references && extra.references.length > 0 ? extra.references.join(" ") : undefined,
    attachments: (extra.attachments ?? []).map((a) => ({
      filename: a.filename,
      contentType: a.contentType,
      ...(a.path ? { path: a.path } : { content: a.content }),
    })),
    // Arquivos locais só pelo caminho que nós mesmos passamos; nada de buscar URLs.
    disableUrlAccess: true,
    disableFileAccess: false,
  } as Mail.Options;
}

export async function buildMessage(options: Mail.Options): Promise<BuiltMessage> {
  const compile = () => new MailComposer(options).compile();
  const node = compile();
  const raw = await node.build();
  const withBcc = compile();
  withBcc.keepBcc = true;
  const rawWithBcc = await withBcc.build();
  const envelope = node.getEnvelope();
  return {
    raw,
    rawWithBcc,
    messageId: node.messageId(),
    envelope: { from: envelope.from || "", to: envelope.to },
  };
}

/** Falha ao abrir a conexão (nenhum comando SMTP enviado ainda): seguro tentar o próximo IP. */
export function isConnectPhaseFailure(err: unknown): boolean {
  const e = (err ?? {}) as { code?: string; command?: string };
  const code = e.code ?? "";
  if (["ECONNREFUSED", "EHOSTUNREACH", "ENETUNREACH"].includes(code)) return true;
  return ["ESOCKET", "ECONNECTION", "ETIMEDOUT"].includes(code) && e.command === "CONN";
}

/** Message-ID estável de uma composição: o mesmo clientId gera sempre o mesmo ID. */
export function messageIdFor(clientId: string, email: string): string {
  const domain = email.split("@")[1]?.toLowerCase().replace(/[^a-z0-9.-]/g, "") || "mandai.local";
  return `<mandai-${clientId}@${domain}>`;
}

/** Envia o conteúdo cru pelo SMTP da conta, com as mesmas regras do teste de conexão (DNS fixado, TLS verificado). */
export async function sendRaw(
  account: MailAccountSecret,
  built: Pick<BuiltMessage, "raw" | "envelope">,
  opts: MailOptions,
): Promise<void> {
  const settings = account.smtp;
  try {
    const target = await resolveMailHost(settings.host, opts.allowPrivateHosts, opts.resolver);
    let lastError: unknown;
    for (const address of target.addresses) {
      const transport = nodemailer.createTransport({
        host: address,
        port: settings.port,
        secure: settings.security === "tls",
        requireTLS: settings.security === "starttls",
        ignoreTLS: settings.security === "none",
        tls: { servername: target.servername, rejectUnauthorized: true },
        auth: { user: account.username, pass: account.password },
        connectionTimeout: opts.connectionTimeoutMs,
        greetingTimeout: opts.connectionTimeoutMs,
        socketTimeout: opts.socketTimeoutMs,
        logger: false,
        debug: false,
      });
      try {
        await transport.sendMail({ envelope: built.envelope, raw: built.raw });
        return;
      } catch (err) {
        lastError = err;
        // Só tenta outro IP se a falha foi na fase de conexão (antes de qualquer comando SMTP):
        // depois disso, repetir poderia enviar duas vezes.
        if (!isConnectPhaseFailure(err)) break;
      } finally {
        transport.close();
      }
    }
    throw lastError;
  } catch (err) {
    const e = (err ?? {}) as { responseCode?: number; code?: string };
    if (e.code === "EENVELOPE" || (e.responseCode && e.responseCode >= 550 && e.responseCode < 560)) {
      throw new MailError("destinatario_recusado", "O servidor recusou um ou mais destinatários. Confira os endereços.");
    }
    throw toMailError(err, "SMTP");
  }
}

export interface SendResult {
  ok: true;
  messageId: string;
  /** Cópia guardada em Enviados (ou o próprio servidor guarda, como no Gmail). */
  sent: { saved: boolean; folder: string | null; byServer: boolean };
}

export interface DraftResult {
  ok: true;
  draft: MessageRef | null;
}

/** Depois do envio: cópia em Enviados, \Answered na original, rascunho antigo removido. Falhas aqui não desfazem o envio. */
export async function afterSend(
  client: ImapFlow,
  account: MailAccountSecret,
  built: BuiltMessage,
  input: Pick<ComposeInput, "mode" | "original" | "draft">,
): Promise<SendResult["sent"]> {
  let sent: SendResult["sent"] = { saved: false, folder: null, byServer: false };
  if (serverSavesSent(account)) {
    sent = { saved: true, folder: null, byServer: true };
  } else {
    try {
      const folder = await findOrCreateSpecial(client, "\\Sent");
      // Já guardada (ex.: envio repetido depois de uma queda)? Não duplica.
      const lock = await client.getMailboxLock(folder, { readOnly: true });
      let exists = false;
      try {
        exists = (await uidsByMessageId(client, built.messageId)).length > 0;
      } finally {
        lock.release();
      }
      if (!exists) await client.append(folder, built.rawWithBcc, ["\\Seen"]);
      sent = { saved: true, folder, byServer: false };
    } catch {
      // A mensagem já foi enviada; só não ficou a cópia.
    }
  }
  if ((input.mode === "reply" || input.mode === "replyAll") && input.original) {
    const ref = input.original;
    await withFolder(client, ref, false, () => client.messageFlagsAdd(String(ref.uid), ["\\Answered"], { uid: true })).catch(
      () => undefined,
    );
  }
  if (input.draft) await removeDraft(client, input.draft).catch(() => undefined);
  return sent;
}

/** Guarda (ou substitui) o rascunho na pasta Rascunhos. */
export async function saveDraft(client: ImapFlow, built: BuiltMessage, previous?: MessageRef): Promise<MessageRef | null> {
  const folder = await findOrCreateSpecial(client, "\\Drafts");
  const appended = await client.append(folder, built.rawWithBcc, ["\\Draft", "\\Seen"]);
  if (previous) await removeDraft(client, previous).catch(() => false);
  if (appended && appended.uid && appended.uidValidity) {
    return { folder, uid: appended.uid, uidValidity: String(appended.uidValidity) };
  }
  // Sem UIDPLUS o servidor não diz o UID: procura pelo Message-ID (o antigo já foi removido/marcado).
  const lock = await client.getMailboxLock(folder, { readOnly: true });
  try {
    const uids = await uidsByMessageId(client, built.messageId);
    if (uids.length === 0 || !client.mailbox) return null;
    return { folder, uid: Math.max(...uids), uidValidity: String(client.mailbox.uidValidity) };
  } finally {
    lock.release();
  }
}
