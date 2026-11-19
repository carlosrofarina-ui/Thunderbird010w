import { ImapFlow, type FetchMessageObject, type MessageStructureObject } from "imapflow";
import nodemailer from "nodemailer";
import type { MailAccountSecret, ServerSettings } from "./accounts.js";
import { HostNotAllowedError, HostNotFoundError, resolveMailHost, type Resolver } from "./hosts.js";

/**
 * Acesso IMAP/SMTP. Decisão: uma conexão por pedido (conecta, faz o trabalho, LOGOUT).
 * - Simples e sem estado: nenhuma conexão fica aberta com a senha em memória entre pedidos.
 * - Sem disputa entre pedidos simultâneos pela pasta selecionada (IMAP tem uma pasta aberta por conexão).
 * - Custo: ~1 RTT de TLS + login por pedido. Para um painel de poucos usuários é aceitável;
 *   um pool com expiração por inatividade pode entrar depois (ex.: no W6, se a lista ficar lenta).
 */

export interface MailOptions {
  /** Permite hosts privados/loopback (só para testes com GreenMail). */
  allowPrivateHosts: boolean;
  resolver: Resolver;
  connectionTimeoutMs: number;
  socketTimeoutMs: number;
}

export const DEFAULT_TIMEOUTS = { connectionTimeoutMs: 15_000, socketTimeoutMs: 60_000 };

/** Erro de e-mail com código estável e mensagem em pt-BR. Nunca inclui a senha nem a resposta crua do servidor. */
export class MailError extends Error {
  constructor(
    public readonly code: string,
    public readonly userMessage: string,
  ) {
    super(code);
  }
}

export function toMailError(err: unknown, protocol: "IMAP" | "SMTP"): MailError {
  if (err instanceof MailError) return err;
  if (err instanceof HostNotAllowedError) {
    return new MailError("host_nao_permitido", "Esse endereço de servidor não é permitido (rede interna ou local).");
  }
  if (err instanceof HostNotFoundError) {
    return new MailError("host_nao_encontrado", `Servidor ${protocol} não encontrado. Confira o endereço.`);
  }
  const e = (err ?? {}) as { code?: string; authenticationFailed?: boolean; responseCode?: number };
  const code = e.code ?? "";
  if (e.authenticationFailed || code === "EAUTH" || code === "AUTHENTICATIONFAILED" || e.responseCode === 535) {
    return new MailError(
      "autenticacao",
      `Usuário ou senha recusados pelo servidor ${protocol}. Em Gmail, Outlook e Yahoo use uma senha de app.`,
    );
  }
  if (code === "ECONNREFUSED") {
    return new MailError("conexao_recusada", `O servidor ${protocol} recusou a conexão. Confira a porta.`);
  }
  if (code === "ETIMEDOUT" || code === "ETIMEOUT" || code === "ESOCKET_TIMEOUT" || /timeout/i.test(code)) {
    return new MailError("tempo_esgotado", `O servidor ${protocol} não respondeu a tempo. Confira o endereço e a porta.`);
  }
  if (code === "ENOTFOUND" || code === "EAI_AGAIN" || code === "EDNS") {
    return new MailError("host_nao_encontrado", `Servidor ${protocol} não encontrado. Confira o endereço.`);
  }
  if (
    /CERT|SSL|TLS|SELF_SIGNED|UNABLE_TO_VERIFY/i.test(code) ||
    code === "ETLS" ||
    code === "EPROTO" ||
    code === "ECONNRESET"
  ) {
    return new MailError(
      "tls",
      `Falha na conexão segura com o servidor ${protocol}. Confira a porta e o tipo de segurança (SSL/TLS ou STARTTLS).`,
    );
  }
  return new MailError("falha_servidor", `Não foi possível falar com o servidor ${protocol}.`);
}

interface Credentials {
  username: string;
  password: string;
}

async function openImap(settings: ServerSettings, creds: Credentials, opts: MailOptions): Promise<ImapFlow> {
  const target = await resolveMailHost(settings.host, opts.allowPrivateHosts, opts.resolver);
  const client = new ImapFlow({
    host: target.address,
    port: settings.port,
    secure: settings.security === "tls",
    doSTARTTLS: settings.security === "starttls" ? true : settings.security === "none" ? false : undefined,
    servername: target.servername,
    tls: { servername: target.servername, rejectUnauthorized: true },
    auth: { user: creds.username, pass: creds.password },
    logger: false,
    disableAutoIdle: true,
    connectionTimeout: opts.connectionTimeoutMs,
    greetingTimeout: opts.connectionTimeoutMs,
    socketTimeout: opts.socketTimeoutMs,
  });
  // Erros de socket depois do connect viram rejeição do comando em andamento; sem isso o processo cairia.
  client.on("error", () => undefined);
  await client.connect();
  return client;
}

/** Abre a conexão IMAP, executa `fn` e sempre encerra. */
export async function withImap<T>(
  account: MailAccountSecret,
  opts: MailOptions,
  fn: (client: ImapFlow) => Promise<T>,
): Promise<T> {
  let client: ImapFlow | undefined;
  try {
    client = await openImap(account.imap, account, opts);
    return await fn(client);
  } catch (err) {
    throw toMailError(err, "IMAP");
  } finally {
    if (client) {
      await client.logout().catch(() => client?.close());
    }
  }
}

export async function verifySmtp(
  settings: ServerSettings,
  creds: Credentials,
  opts: MailOptions,
): Promise<void> {
  try {
    const target = await resolveMailHost(settings.host, opts.allowPrivateHosts, opts.resolver);
    const transport = nodemailer.createTransport({
      host: target.address,
      port: settings.port,
      secure: settings.security === "tls",
      requireTLS: settings.security === "starttls",
      ignoreTLS: settings.security === "none",
      tls: { servername: target.servername, rejectUnauthorized: true },
      auth: { user: creds.username, pass: creds.password },
      connectionTimeout: opts.connectionTimeoutMs,
      greetingTimeout: opts.connectionTimeoutMs,
      socketTimeout: opts.socketTimeoutMs,
      logger: false,
      debug: false,
    });
    try {
      await transport.verify();
    } finally {
      transport.close();
    }
  } catch (err) {
    throw toMailError(err, "SMTP");
  }
}

export interface ConnectionTestResult {
  imap: { ok: true } | { ok: false; code: string; message: string };
  smtp: { ok: true } | { ok: false; code: string; message: string };
}

export async function testConnection(account: MailAccountSecret, opts: MailOptions): Promise<ConnectionTestResult> {
  const [imap, smtp] = await Promise.all([
    withImap(account, opts, async () => undefined).then(
      () => ({ ok: true }) as const,
      (e: MailError) => ({ ok: false, code: e.code, message: e.userMessage }) as const,
    ),
    verifySmtp(account.smtp, account, opts).then(
      () => ({ ok: true }) as const,
      (e: MailError) => ({ ok: false, code: e.code, message: e.userMessage }) as const,
    ),
  ]);
  return { imap, smtp };
}

export interface FolderInfo {
  path: string;
  name: string;
  delimiter: string;
  specialUse: string | null;
  unseen: number | null;
}

const SPECIAL_ORDER = ["\\Inbox", "\\Flagged", "\\Drafts", "\\Sent", "\\Archive", "\\Junk", "\\Trash"];

export async function listFolders(client: ImapFlow): Promise<FolderInfo[]> {
  const list = await client.list({ statusQuery: { unseen: true } });
  const folders = list
    .filter((f) => !f.flags.has("\\Noselect") && !f.flags.has("\\NonExistent"))
    .map((f) => ({
      path: f.path,
      name: f.path.toUpperCase() === "INBOX" ? "Caixa de entrada" : f.name,
      delimiter: f.delimiter,
      specialUse: f.path.toUpperCase() === "INBOX" ? "\\Inbox" : (f.specialUse ?? null),
      unseen: f.status?.unseen ?? null,
    }));
  const rank = (f: FolderInfo) => {
    const i = f.specialUse ? SPECIAL_ORDER.indexOf(f.specialUse) : -1;
    return i === -1 ? SPECIAL_ORDER.length : i;
  };
  return folders.sort((a, b) => rank(a) - rank(b) || a.path.localeCompare(b.path, "pt-BR"));
}

export interface Address {
  name: string;
  address: string;
}

export interface MessageSummary {
  uid: number;
  subject: string;
  from: Address | null;
  date: string | null;
  seen: boolean;
  flagged: boolean;
  answered: boolean;
  hasAttachments: boolean;
  size: number | null;
}

export interface MessagePage {
  total: number;
  page: number;
  pageSize: number;
  messages: MessageSummary[];
}

export async function listMessages(
  client: ImapFlow,
  folder: string,
  page: number,
  pageSize: number,
  query: string,
): Promise<MessagePage> {
  const lock = await client.getMailboxLock(folder, { readOnly: true });
  try {
    const exists = client.mailbox ? client.mailbox.exists : 0;
    const fetchQuery = { uid: true, envelope: true, flags: true, bodyStructure: true, size: true } as const;
    let fetched: FetchMessageObject[] = [];
    let total: number;

    if (query) {
      const uids = (await client.search({ or: [{ subject: query }, { from: query }] }, { uid: true })) || [];
      const sorted = [...uids].sort((a, b) => b - a);
      total = sorted.length;
      const slice = sorted.slice(page * pageSize, (page + 1) * pageSize);
      if (slice.length > 0) fetched = await client.fetchAll(slice.join(","), fetchQuery, { uid: true });
    } else {
      total = exists;
      // Sequência mais nova = número maior. Página 0 = as mais recentes.
      const end = exists - page * pageSize;
      const start = Math.max(1, end - pageSize + 1);
      if (end >= 1) fetched = await client.fetchAll(`${start}:${end}`, fetchQuery);
    }

    const messages = fetched.map(toSummary).sort((a, b) => b.uid - a.uid);
    return { total, page, pageSize, messages };
  } finally {
    lock.release();
  }
}

function toSummary(m: FetchMessageObject): MessageSummary {
  const from = m.envelope?.from?.[0];
  const date = m.envelope?.date ?? m.internalDate;
  return {
    uid: m.uid,
    subject: m.envelope?.subject ?? "",
    from: from ? { name: from.name ?? "", address: from.address ?? "" } : null,
    date: date ? new Date(date).toISOString() : null,
    seen: m.flags?.has("\\Seen") ?? false,
    flagged: m.flags?.has("\\Flagged") ?? false,
    answered: m.flags?.has("\\Answered") ?? false,
    hasAttachments: m.bodyStructure ? hasAttachments(m.bodyStructure) : false,
    size: m.size ?? null,
  };
}

/** Anexo = parte marcada como "attachment" ou parte não textual com nome de arquivo. */
export function hasAttachments(node: MessageStructureObject): boolean {
  if (node.childNodes && node.childNodes.length > 0) return node.childNodes.some(hasAttachments);
  const disposition = node.disposition?.toLowerCase();
  if (disposition === "attachment") return true;
  const filename = node.dispositionParameters?.filename ?? node.parameters?.name;
  const type = node.type?.toLowerCase() ?? "";
  return Boolean(filename) && disposition !== "inline" && !type.startsWith("text/");
}
