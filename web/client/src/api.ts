export interface SessionInfo {
  user: { username: string; isAdmin: boolean };
  csrfToken: string;
}

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    public readonly retryAfter?: number,
    /** Mensagem em pt-BR enviada pelo servidor (erros de e-mail e de validação). */
    public readonly serverMessage?: string,
  ) {
    super(code);
  }
}

let csrfToken = "";

async function request<T>(method: string, url: string, body?: unknown, signal?: AbortSignal): Promise<T> {
  const headers: Record<string, string> = {};
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (method !== "GET" && csrfToken) headers["X-CSRF-Token"] = csrfToken;
  const res = await fetch(url, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
    credentials: "same-origin",
    signal,
  });
  const data = (await res.json().catch(() => ({}))) as Record<string, unknown>;
  if (!res.ok) {
    throw new ApiError(
      res.status,
      String(data.error ?? "erro"),
      data.retryAfter as number | undefined,
      typeof data.message === "string" ? data.message : undefined,
    );
  }
  return data as T;
}

export async function getSession(): Promise<SessionInfo | null> {
  try {
    const s = await request<SessionInfo>("GET", "/api/session");
    csrfToken = s.csrfToken;
    return s;
  } catch (e) {
    if (e instanceof ApiError && e.status === 401) return null;
    throw e;
  }
}

export async function login(username: string, password: string): Promise<SessionInfo> {
  const s = await request<SessionInfo>("POST", "/api/login", { username, password });
  csrfToken = s.csrfToken;
  return s;
}

export async function logout(): Promise<void> {
  await request("POST", "/api/logout");
  csrfToken = "";
}

// ---- Segurança (W7): sessões, senha, usuários e auditoria ----

export interface SessionItem {
  id: string;
  createdAt: number;
  lastSeen: number;
  ip: string;
  userAgent: string;
  current: boolean;
}

export interface UserItem {
  id: number;
  username: string;
  isAdmin: boolean;
  createdAt: number;
}

export interface AuditItem {
  id: number;
  ts: number;
  event: string;
  username: string | null;
  ip: string | null;
  detail: string | null;
}

export const listSessions = () => request<{ sessions: SessionItem[] }>("GET", "/api/sessions");
export const revokeSession = (id: string) => request("DELETE", `/api/sessions/${encodeURIComponent(id)}`);
export async function revokeAllSessions(): Promise<void> {
  await request("POST", "/api/sessions/revoke-all");
  csrfToken = "";
}
export async function changePassword(currentPassword: string, newPassword: string): Promise<void> {
  const r = await request<{ csrfToken: string }>("POST", "/api/password", { currentPassword, newPassword });
  csrfToken = r.csrfToken;
}
export const listUsers = () => request<{ users: UserItem[] }>("GET", "/api/users");
export const createUser = (username: string, password: string, isAdmin: boolean) =>
  request("POST", "/api/users", { username, password, isAdmin });
export const removeUser = (id: number) => request("DELETE", `/api/users/${id}`);
export const listAudit = () => request<{ entries: AuditItem[] }>("GET", "/api/audit?limit=100");

// ---- Contas e e-mails (W3) ----

export type Security = "tls" | "starttls" | "none";

export interface ServerSettings {
  host: string;
  port: number;
  security: Security;
}

export interface MailAccount {
  id: number;
  label: string;
  email: string;
  username: string;
  imap: ServerSettings;
  smtp: ServerSettings;
  /** IMAP funciona, mas o envio não: o servidor recusa enviar, responder e encaminhar por esta conta. */
  readOnly: boolean;
}

export interface AccountForm extends Omit<MailAccount, "id"> {
  password: string;
}

export interface MailPreset {
  id: string;
  name: string;
  domains: string[];
  imap: ServerSettings;
  smtp: ServerSettings;
  hint: string;
}

export type CheckResult = { ok: true } | { ok: false; code: string; message: string };

export interface ConnectionTest {
  ok: boolean;
  imap: CheckResult;
  smtp: CheckResult;
}

export interface Folder {
  path: string;
  name: string;
  delimiter: string;
  specialUse: string | null;
  unseen: number | null;
}

export interface MessageSummary {
  uid: number;
  subject: string;
  from: { name: string; address: string } | null;
  date: string | null;
  seen: boolean;
  flagged: boolean;
  answered: boolean;
  hasAttachments: boolean;
}

export interface MessagePage {
  total: number;
  uidValidity: string;
  /** Cursor da próxima página (mais antigas); null = acabou. */
  nextBefore: number | null;
  /** A busca considerou só os resultados mais recentes. */
  truncated: boolean;
  messages: MessageSummary[];
}

export interface MailServerConfig {
  allowInsecure: boolean;
  imapPorts: number[];
  smtpPorts: number[];
}

/** Texto amigável para um erro da API. */
export function describeError(e: unknown, fallback: string): string {
  if (e instanceof ApiError && e.serverMessage) return e.serverMessage;
  if (e instanceof ApiError && e.status === 401) return "Sua sessão expirou. Entre de novo.";
  return fallback;
}

export const getPresets = () => request<{ presets: MailPreset[] }>("GET", "/api/mail/presets").then((r) => r.presets);
export const listAccounts = () => request<{ accounts: MailAccount[] }>("GET", "/api/accounts").then((r) => r.accounts);
export const createAccount = (form: AccountForm) =>
  request<{ account: MailAccount }>("POST", "/api/accounts", form).then((r) => r.account);
export const updateAccount = (id: number, form: AccountForm) =>
  request<{ account: MailAccount }>("PUT", `/api/accounts/${id}`, form).then((r) => r.account);
export const deleteAccount = (id: number) => request("DELETE", `/api/accounts/${id}`);
/** O servidor limita o teste a ~20 s; a tela desiste um pouco depois para nunca ficar em "Testando…". */
export const TEST_ABORT_MS = 30_000;
export const testAccount = (form: AccountForm, id?: number, signal?: AbortSignal) =>
  request<ConnectionTest>("POST", "/api/accounts/test", { ...form, id }, signal);
export const listFolders = (id: number) =>
  request<{ folders: Folder[] }>("GET", `/api/accounts/${id}/folders`).then((r) => r.folders);
export const getMailConfig = () => request<MailServerConfig>("GET", "/api/mail/config");
export const listMessages = (id: number, folder: string, q: string, cursor?: { before: number; uidValidity: string }) => {
  const params = new URLSearchParams({ folder });
  if (q) params.set("q", q);
  if (cursor) {
    params.set("before", String(cursor.before));
    params.set("uidValidity", cursor.uidValidity);
  }
  return request<MessagePage>("GET", `/api/accounts/${id}/messages?${params.toString()}`);
};

export interface Address {
  name: string;
  address: string;
}

export interface AttachmentInfo {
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
  /** Texto puro; vazio quando há HTML. */
  text: string;
  /** Tem corpo HTML, servido limpo por bodyUrl() (num iframe sandbox). */
  hasHtml: boolean;
  blockedImages: number;
  attachments: AttachmentInfo[];
  tooLarge: boolean;
}

export interface MessageRef {
  accountId: number;
  folder: string;
  uid: number;
  uidValidity: string;
}

const messagePath = (ref: MessageRef) => `/api/accounts/${ref.accountId}/messages/${ref.uid}`;

const refQuery = (ref: MessageRef) => new URLSearchParams({ folder: ref.folder, uidValidity: ref.uidValidity });

export const readMessage = (ref: MessageRef) =>
  request<{ message: ReadMessage }>("GET", `${messagePath(ref)}?${refQuery(ref).toString()}`).then((r) => r.message);

/** URL do corpo HTML (documento próprio, com CSP própria); images=1 libera imagens https. */
export const bodyUrl = (ref: MessageRef, showImages: boolean) => {
  const params = refQuery(ref);
  if (showImages) params.set("images", "1");
  return `${messagePath(ref)}/body?${params.toString()}`;
};

export const setMessageFlags = (ref: MessageRef, flags: { seen?: boolean; flagged?: boolean }) =>
  request("POST", `${messagePath(ref)}/flags`, { folder: ref.folder, uidValidity: ref.uidValidity, ...flags });

export const deleteMessage = (ref: MessageRef, permanent = false) =>
  request<{ result: "movida" | "copiada"; trash: string } | { result: "excluida" }>("POST", `${messagePath(ref)}/delete`, {
    folder: ref.folder,
    uidValidity: ref.uidValidity,
    permanent,
  });

export const attachmentUrl = (ref: MessageRef, part: string) =>
  `${messagePath(ref)}/attachments/${encodeURIComponent(part)}?${new URLSearchParams({
    folder: ref.folder,
    uidValidity: ref.uidValidity,
  }).toString()}`;

// ---- Escrita (W5) ----

export type ComposeMode = "new" | "reply" | "replyAll" | "forward";

export interface ComposePrefill {
  to: Address[];
  cc: Address[];
  subject: string;
  text: string;
  attachments: { part: string; filename: string; size: number | null }[];
}

export interface UploadInfo {
  id: string;
  filename: string;
  contentType: string;
  size: number;
}

export interface ServerRef {
  folder: string;
  uid: number;
  uidValidity: string;
}

/** Mensagem como o servidor espera (destinatários como texto "Nome <a@b>, c@d"). */
export interface OutgoingMessage {
  mode: ComposeMode;
  to: string;
  cc: string;
  bcc: string;
  subject: string;
  text: string;
  uploads: string[];
  forwardAttachments: boolean;
  original?: ServerRef;
  draft?: ServerRef | null;
  clientId: string;
}

export interface SendResult {
  ok: true;
  messageId: string;
  sent: { saved: boolean; folder: string | null; byServer: boolean };
}

export const prepareCompose = (ref: MessageRef, mode: Exclude<ComposeMode, "new">) =>
  request<{ draft: ComposePrefill }>(
    "GET",
    `/api/accounts/${ref.accountId}/compose?${new URLSearchParams({
      mode,
      folder: ref.folder,
      uid: String(ref.uid),
      uidValidity: ref.uidValidity,
    }).toString()}`,
  ).then((r) => r.draft);

export const sendMessage = (accountId: number, msg: OutgoingMessage) =>
  request<SendResult>("POST", `/api/accounts/${accountId}/send`, { ...msg, draft: msg.draft ?? undefined });

export const saveDraft = (accountId: number, msg: OutgoingMessage) =>
  request<{ ok: true; draft: ServerRef | null }>("POST", `/api/accounts/${accountId}/drafts`, {
    ...msg,
    draft: msg.draft ?? undefined,
  });

/** Envia um arquivo como corpo cru (sem multipart); o nome vai codificado no cabeçalho. */
export async function uploadFile(file: File): Promise<UploadInfo> {
  const res = await fetch("/api/uploads", {
    method: "POST",
    headers: {
      "Content-Type": "application/octet-stream",
      "X-Filename": encodeURIComponent(file.name),
      "X-Content-Type": file.type || "application/octet-stream",
      "X-CSRF-Token": csrfToken,
    },
    body: file,
    credentials: "same-origin",
  });
  const data = (await res.json().catch(() => ({}))) as Record<string, unknown>;
  if (!res.ok) {
    throw new ApiError(
      res.status,
      String(data.error ?? "erro"),
      undefined,
      typeof data.message === "string" ? data.message : undefined,
    );
  }
  return data.upload as UploadInfo;
}

export const removeUpload = (id: string) => request("DELETE", `/api/uploads/${id}`);

// ---- IA (W6) ----

export interface AiSettings {
  configured: boolean;
  /** Últimos 4 caracteres da chave guardada; a chave inteira nunca volta do servidor. */
  last4: string | null;
  model: string;
  defaultModel: string;
}

export interface DigestItem {
  uid: number;
  subject: string;
  from: string;
  date: string | null;
  summary: string;
}

export interface Digest {
  items: DigestItem[];
  totalUnread: number;
  folder: string;
  uidValidity: string;
}

export type AiKind = "summary" | "reply" | "actions";

export const getAiSettings = () => request<AiSettings>("GET", "/api/ai/settings");
export const saveAiSettings = (input: { apiKey?: string; model?: string }) =>
  request<AiSettings>("PUT", "/api/ai/settings", input);
export const removeAiSettings = () => request<AiSettings>("DELETE", "/api/ai/settings");

/** Pede à IA um resumo, uma resposta sugerida ou as ações de um e-mail. O resultado é sempre texto puro. */
export const askAi = (ref: MessageRef, kind: AiKind) =>
  request<{ text: string }>("POST", `${messagePath(ref)}/ai/${kind}`, {
    folder: ref.folder,
    uidValidity: ref.uidValidity,
    timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone,
  }).then((r) => r.text);

export const aiDigest = (accountId: number, count: 5 | 10 | 20) =>
  request<Digest>("POST", `/api/accounts/${accountId}/ai/digest`, { count });
