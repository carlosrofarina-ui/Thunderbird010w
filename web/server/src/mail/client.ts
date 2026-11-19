import { ImapFlow, type FetchMessageObject, type MessageStructureObject } from "imapflow";
import nodemailer from "nodemailer";
import type { MailAccountSecret, ServerSettings } from "./accounts.js";
import { HostNotAllowedError, HostNotFoundError, resolveMailHost, type Resolver } from "./hosts.js";

/**
 * Acesso IMAP/SMTP. Decisão: uma conexão por pedido (conecta, faz o trabalho, LOGOUT).
 * - Simples e sem estado: nenhuma conexão fica aberta com a senha em memória entre pedidos.
 * - Sem disputa entre pedidos simultâneos pela pasta selecionada (IMAP tem uma pasta aberta por conexão).
 * - Custo: ~1 RTT de TLS + login por pedido. Para um painel de poucos usuários é aceitável;
 *   um pool com expiração por inatividade pode entrar depois, se a lista ficar lenta.
 */

export interface MailOptions {
  /** Permite hosts privados/loopback (só testes com GreenMail). */
  allowPrivateHosts: boolean;
  resolver: Resolver;
  connectionTimeoutMs: number;
  socketTimeoutMs: number;
  /** Tempo máximo do LOGOUT educado antes de derrubar o socket. */
  logoutTimeoutMs: number;
}

export const DEFAULT_TIMEOUTS = { connectionTimeoutMs: 15_000, socketTimeoutMs: 60_000, logoutTimeoutMs: 3_000 };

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

/** Erros que indicam problema só daquele endereço (vale tentar o próximo IP do mesmo nome). */
function isAddressLevelFailure(err: unknown): boolean {
  const code = (err as { code?: string } | null)?.code ?? "";
  return ["ECONNREFUSED", "ETIMEDOUT", "EHOSTUNREACH", "ENETUNREACH", "ECONNRESET"].includes(code) || /timeout/i.test(code);
}

interface Credentials {
  username: string;
  password: string;
}

async function openImap(settings: ServerSettings, creds: Credentials, opts: MailOptions): Promise<ImapFlow> {
  const target = await resolveMailHost(settings.host, opts.allowPrivateHosts, opts.resolver);
  let lastError: unknown;
  for (const address of target.addresses) {
    const client = new ImapFlow({
      host: address,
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
    try {
      await client.connect();
      return client;
    } catch (err) {
      client.close();
      lastError = err;
      if (!isAddressLevelFailure(err)) break;
    }
  }
  throw lastError;
}

/** LOGOUT educado com prazo curto; depois disso, derruba o socket. */
async function closeGracefully(client: ImapFlow, timeoutMs: number): Promise<void> {
  let timer: NodeJS.Timeout | undefined;
  const timeout = new Promise<void>((resolve) => {
    timer = setTimeout(resolve, timeoutMs);
  });
  try {
    await Promise.race([client.logout().catch(() => undefined), timeout]);
  } finally {
    clearTimeout(timer);
    client.close();
  }
}

/** Abre a conexão IMAP, executa `fn` e sempre encerra. */
export async function withImap<T>(
  account: Credentials & { imap: ServerSettings },
  opts: MailOptions,
  fn: (client: ImapFlow) => Promise<T>,
): Promise<T> {
  let client: ImapFlow | undefined;
  let result: T;
  try {
    client = await openImap(account.imap, account, opts);
    result = await fn(client);
  } catch (err) {
    // Em erro a conexão pode estar num estado ruim: fecha direto, sem LOGOUT.
    client?.close();
    throw toMailError(err, "IMAP");
  }
  await closeGracefully(client, opts.logoutTimeoutMs);
  return result;
}

export async function verifySmtp(settings: ServerSettings, creds: Credentials, opts: MailOptions): Promise<void> {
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
        auth: { user: creds.username, pass: creds.password },
        connectionTimeout: opts.connectionTimeoutMs,
        greetingTimeout: opts.connectionTimeoutMs,
        socketTimeout: opts.socketTimeoutMs,
        logger: false,
        debug: false,
      });
      try {
        await transport.verify();
        return;
      } catch (err) {
        lastError = err;
        if (!isAddressLevelFailure(err)) break;
      } finally {
        transport.close();
      }
    }
    throw lastError;
  } catch (err) {
    throw toMailError(err, "SMTP");
  }
}

export type CheckResult = { ok: true } | { ok: false; code: string; message: string };

export interface ConnectionTestResult {
  imap: CheckResult;
  smtp: CheckResult;
}

export async function testConnection(account: MailAccountSecret, opts: MailOptions): Promise<ConnectionTestResult> {
  const asResult = (p: Promise<unknown>): Promise<CheckResult> =>
    p.then(
      () => ({ ok: true }) as const,
      (e: MailError) => ({ ok: false, code: e.code, message: e.userMessage }) as const,
    );
  const [imap, smtp] = await Promise.all([
    asResult(withImap(account, opts, async () => undefined)),
    asResult(verifySmtp(account.smtp, account, opts)),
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
  /** Total de mensagens na pasta (ou de resultados considerados, na busca). */
  total: number;
  /** UIDVALIDITY da pasta: se mudar entre páginas, os UIDs não valem mais e a lista recomeça. */
  uidValidity: string;
  /** Cursor da próxima página (passe como `before`); null = acabou. */
  nextBefore: number | null;
  /** A busca considerou só as mensagens mais recentes (limite de resultados). */
  truncated: boolean;
  messages: MessageSummary[];
}

export interface ListOptions {
  folder: string;
  pageSize: number;
  /** Só mensagens com UID menor que este (cursor). */
  before?: number;
  query: string;
  /** UIDVALIDITY que o cliente conhece; se diferente, a pasta mudou. */
  uidValidity?: string;
  /** Limite de resultados de busca considerados (padrão MAX_SEARCH_RESULTS). */
  maxSearchResults?: number;
}

/** Máximo de resultados de busca considerados (os mais recentes). */
export const MAX_SEARCH_RESULTS = 5000;

export class FolderChangedError extends MailError {
  constructor() {
    super("pasta_mudou", "A pasta mudou no servidor. A lista foi recarregada.");
  }
}

export async function listMessages(client: ImapFlow, opts: ListOptions): Promise<MessagePage> {
  const lock = await client.getMailboxLock(opts.folder, { readOnly: true });
  try {
    const mailbox = client.mailbox;
    if (!mailbox) throw new MailError("falha_servidor", "Não foi possível abrir a pasta.");
    const uidValidity = String(mailbox.uidValidity);
    if (opts.uidValidity !== undefined && opts.uidValidity !== uidValidity) throw new FolderChangedError();

    let truncated = false;
    let candidates: number[];
    let total: number;
    const range = opts.before !== undefined ? `1:${opts.before - 1}` : undefined;
    if (opts.before !== undefined && opts.before <= 1) {
      candidates = [];
      total = opts.query ? 0 : mailbox.exists;
    } else if (opts.query) {
      const found = (await client.search({ or: [{ subject: opts.query }, { from: opts.query }] }, { uid: true })) || [];
      const newest = [...found].sort((a, b) => b - a);
      const max = opts.maxSearchResults ?? MAX_SEARCH_RESULTS;
      truncated = newest.length > max;
      const considered = newest.slice(0, max);
      total = considered.length;
      candidates = opts.before !== undefined ? considered.filter((u) => u < opts.before!) : considered;
    } else {
      total = mailbox.exists;
      const found = (await client.search(range ? { uid: range } : { all: true }, { uid: true })) || [];
      candidates = [...found].sort((a, b) => b - a);
    }

    const pageUids = candidates.slice(0, opts.pageSize);
    let fetched: FetchMessageObject[] = [];
    if (pageUids.length > 0) {
      fetched = await client.fetchAll(
        pageUids.join(","),
        { uid: true, envelope: true, flags: true, bodyStructure: true, size: true },
        { uid: true },
      );
    }
    const messages = fetched.map(toSummary).sort((a, b) => b.uid - a.uid);
    const nextBefore = candidates.length > opts.pageSize ? pageUids[pageUids.length - 1] : null;
    return { total, uidValidity, nextBefore, truncated, messages };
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
