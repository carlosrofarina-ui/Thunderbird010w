import type { FastifyInstance, FastifyReply, FastifyRequest } from "fastify";
import { AccountStore, sameConnectionTarget, validateAccountInput, type MailAccountSecret } from "./accounts.js";
import { listFolders, listMessages, MailError, testConnection, withImap, type MailOptions } from "./client.js";
import type { Readable } from "node:stream";
import {
  ConnectionSlots,
  DEFAULT_MAIL_LIMITS,
  QuotaWindow,
  Semaphore,
  WindowCounter,
  type MailLimitConfig,
} from "./limits.js";
import { PRESETS } from "./presets.js";
import { ParsedCache, parsedCacheKey } from "./cache.js";
import {
  afterSend,
  buildMailOptions,
  buildMessage,
  loadOriginal,
  MAX_TOTAL_ATTACHMENTS,
  messageIdFor,
  prepareFromOriginal,
  saveDraft,
  sendRaw,
  validateComposeInput,
  type ComposeMode,
  type OutgoingAttachment,
} from "./compose.js";
import { MAX_UPLOAD_BYTES, UploadError, UploadStore } from "./uploads.js";
import {
  bodyHtml,
  deleteMessage,
  downloadAttachment,
  readMessage,
  readMessageBody,
  setFlags,
  type MessageRef,
} from "./read.js";

const DEFAULT_PAGE_SIZE = 50;
const MAX_PAGE_SIZE = 100;
const MAX_QUERY = 200;
const MAX_FOLDER = 512;

/** Portas padrão permitidas; outras só via MANDAI_EXTRA_MAIL_PORTS (evita usar o servidor para varrer portas). */
export const IMAP_PORTS = [143, 993];
export const SMTP_PORTS = [25, 465, 587, 2525];

const FIELD_MESSAGES: Record<string, string> = {
  email: "Informe um e-mail válido.",
  label: "Nome da conta muito longo.",
  username: "Usuário muito longo.",
  password: "Informe a senha.",
  password_reuse: "Ao trocar servidor, porta, segurança ou usuário, informe a senha de novo.",
  imap: "Confira o servidor IMAP (endereço, porta e segurança).",
  smtp: "Confira o servidor SMTP (endereço, porta e segurança).",
  imap_port: `Porta IMAP não permitida. Use ${IMAP_PORTS.join(" ou ")}.`,
  smtp_port: `Porta SMTP não permitida. Use ${SMTP_PORTS.join(", ")}.`,
  security: "Conexão sem criptografia não é permitida. Use SSL/TLS ou STARTTLS.",
  to: "Confira os endereços em Para.",
  cc: "Confira os endereços em Cc.",
  bcc: "Confira os endereços em Cco.",
  recipients: "Informe pelo menos um destinatário.",
  recipients_limit: "Destinatários demais (máximo 100).",
  subject: "Assunto inválido ou longo demais.",
  text: "Texto longo demais.",
  uploads: "Anexo não encontrado ou expirado. Anexe o arquivo de novo.",
  original: "Mensagem original inválida.",
  clientId: "Identificador da mensagem inválido.",
  filename: "Nome de arquivo inválido.",
};

/** Status HTTP dos erros de e-mail que não são falha do servidor remoto. */
export const ERROR_STATUS: Record<string, number> = {
  pasta_mudou: 409,
  confirmar_exclusao: 409,
  exclusao_nao_suportada: 409,
  sem_html: 404,
  mensagem_nao_encontrada: 404,
  anexo_nao_encontrado: 404,
  anexo_grande: 413,
  original_grande: 413,
  anexos_grandes: 413,
  destinatario_recusado: 400,
  conta_somente_leitura: 409,
};

/** Envios por usuário a cada hora (protege a reputação da conta e evita uso como disparador de spam). */
const SENDS_PER_HOUR = 30;
/** Destinatários (Para + Cc + Cco) por usuário a cada hora. */
const RECIPIENTS_PER_HOUR = 300;
const HOUR_MS = 60 * 60 * 1000;
/** Por quanto tempo um envio repetido com o mesmo clientId devolve o resultado anterior. */
const IDEMPOTENCY_TTL_MS = HOUR_MS;
const COMPOSE_BODY_LIMIT = 2 * 1024 * 1024;

/** Pasta: texto sem quebra de linha nem caractere nulo. */
function validFolder(folder: unknown): folder is string {
  return typeof folder === "string" && folder.length > 0 && folder.length <= MAX_FOLDER && !/[\r\n\0]/.test(folder);
}

/** Mensagem identificada por pasta + UID + UIDVALIDITY (sem o UIDVALIDITY, um UID antigo poderia apontar para outra). */
export function parseMessageRef(rawUid: unknown, folder: unknown, uidValidity: unknown): MessageRef | { field: string } {
  const uid = Number(rawUid);
  if (!Number.isInteger(uid) || uid < 1 || uid > 0xffffffff) return { field: "uid" };
  if (!validFolder(folder)) return { field: "folder" };
  if (typeof uidValidity !== "string" || !/^\d{1,20}$/.test(uidValidity)) return { field: "uidValidity" };
  return { folder, uid, uidValidity };
}

/** Content-Disposition com nome ASCII de reserva e o nome real em UTF-8 (RFC 6266/5987). */
export function contentDisposition(filename: string): string {
  const ascii = filename
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/[^\x20-\x7e]/g, "_")
    .replace(/["\\]/g, "_");
  const encoded = encodeURIComponent(filename).replace(/['()*]/g, (c) => `%${c.charCodeAt(0).toString(16).toUpperCase()}`);
  return `attachment; filename="${ascii || "anexo"}"; filename*=UTF-8''${encoded}`;
}

/**
 * CSP do corpo do e-mail: nada de scripts (sandbox também no cabeçalho, caso a URL seja aberta fora do
 * iframe), só imagens embutidas e, se pedido, https; só pode ser emoldurado pelo próprio painel.
 */
export function bodyCsp(images: boolean): string {
  return (
    `default-src 'none'; img-src data:${images ? " https:" : ""}; style-src 'unsafe-inline'; font-src data:; ` +
    "frame-ancestors 'self'; base-uri 'none'; form-action 'none'; sandbox allow-popups allow-popups-to-escape-sandbox"
  );
}

const BODY_STYLE =
  "body{margin:0;padding:16px;font:15px/1.5 system-ui,sans-serif;color:#1c1d22;background:#fff;" +
  "word-wrap:break-word;overflow-wrap:anywhere}img{max-width:100%;height:auto}table{max-width:100%}pre{white-space:pre-wrap}" +
  ".aviso{color:#5d6070;text-align:center;margin-top:48px}";

/** Documento do corpo: o HTML limpo, links em outra aba. */
function bodyDocument(html: string): string {
  return (
    '<!doctype html><html><head><meta charset="utf-8">' +
    '<meta name="viewport" content="width=device-width, initial-scale=1">' +
    '<meta name="referrer" content="no-referrer"><base target="_blank">' +
    `<style>${BODY_STYLE}</style></head><body>${html}</body></html>`
  );
}

function escapeHtml(text: string): string {
  return text.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
}

export interface MailRouteOptions {
  mail: MailOptions;
  allowInsecure: boolean;
  extraPorts: number[];
  limits?: Partial<MailLimitConfig>;
  now?: () => number;
  /** Cache das mensagens analisadas (testes injetam um próprio). */
  parsedCache?: ParsedCache;
  /** Anexos enviados antes do envio (testes injetam um próprio). */
  uploads?: UploadStore;
  /** Envios por hora por usuário. */
  sendsPerHour?: number;
  /** Destinatários por hora por usuário. */
  recipientsPerHour?: number;
}

const tooBig = () => new MailError("anexos_grandes", "Os anexos passam de 20 MB no total.");

export function registerMailRoutes(app: FastifyInstance, store: AccountStore, options: MailRouteOptions): MailRuntime {
  const { mail } = options;
  const limits = { ...DEFAULT_MAIL_LIMITS, ...options.limits };
  const slots = new ConnectionSlots(limits);
  const parsedCache = options.parsedCache ?? new ParsedCache();
  const testCounter = new WindowCounter(limits.testsPerWindow, limits.testWindowMs, options.now);
  const now = options.now ?? Date.now;
  const sendsPerHour = options.sendsPerHour ?? SENDS_PER_HOUR;
  const recipientsPerHour = options.recipientsPerHour ?? RECIPIENTS_PER_HOUR;
  const sendCounter = new QuotaWindow(sendsPerHour, HOUR_MS, now);
  const recipientCounter = new QuotaWindow(recipientsPerHour, HOUR_MS, now);
  const uploadSlots = new Semaphore(2, 8);
  /** Resultado dos envios por usuário + clientId ("pending" enquanto envia). */
  const sentResults = new Map<string, { pending: true; expires: number } | { pending?: false; result: unknown; expires: number }>();
  const pruneSentResults = () => {
    const t = now();
    for (const [k, v] of sentResults) if (v.expires <= t) sentResults.delete(k);
  };
  const uploads = options.uploads ?? new UploadStore(options.now);
  app.addHook("onClose", async () => uploads.close());
  const imapPorts = new Set([...IMAP_PORTS, ...options.extraPorts]);
  const smtpPorts = new Set([...SMTP_PORTS, ...options.extraPorts]);

  // Todas as rotas daqui exigem sessão; o CSRF dos métodos que alteram estado já é checado no onRequest global.
  const requireSession = async (req: FastifyRequest, reply: FastifyReply) => {
    if (!req.session) return reply.code(401).send({ error: "nao_autenticado" });
  };
  const userId = (req: FastifyRequest) => req.session!.user.id;

  const parseId = (raw: unknown): number | null => {
    const id = Number(raw);
    return Number.isInteger(id) && id > 0 ? id : null;
  };

  const invalid = (reply: FastifyReply, field: string) =>
    reply.code(400).send({ error: "dados_invalidos", field, message: FIELD_MESSAGES[field] ?? "Dados inválidos." });

  const tooMany = (reply: FastifyReply, retryAfter: number) => {
    reply.header("Retry-After", String(retryAfter));
    return reply.code(429).send({
      error: "muitas_conexoes",
      message: "Muitas conexões de e-mail ao mesmo tempo. Aguarde um instante e tente de novo.",
    });
  };

  /** Valida o corpo e aplica as regras do servidor (portas, criptografia). */
  const parseInput = (body: unknown, requirePassword: boolean) => {
    const result = validateAccountInput(body, requirePassword);
    if (!result.ok) return result;
    const v = result.value;
    if (!imapPorts.has(v.imap.port)) return { ok: false as const, field: "imap_port" };
    if (!smtpPorts.has(v.smtp.port)) return { ok: false as const, field: "smtp_port" };
    if (!options.allowInsecure && (v.imap.security === "none" || v.smtp.security === "none")) {
      return { ok: false as const, field: "security" };
    }
    return result;
  };

  /** Roda `fn` com `count` conexões reservadas para o usuário; 429 se passar do limite. */
  async function withSlots<T>(req: FastifyRequest, reply: FastifyReply, count: number, fn: () => Promise<T>) {
    const release = slots.acquire(userId(req), count);
    if (!release) return tooMany(reply, 2);
    try {
      return await fn();
    } catch (err) {
      if (err instanceof MailError) {
        const status = ERROR_STATUS[err.code] ?? 502;
        return reply.code(status).send({ error: err.code, message: err.userMessage });
      }
      throw err;
    } finally {
      release();
    }
  }

  app.register(async (scope) => {
    scope.addHook("preHandler", requireSession);

    scope.get("/api/mail/presets", async () => ({ presets: PRESETS }));

    // O que o servidor aceita: a tela esconde o que não for permitido (ex.: conexão sem criptografia).
    scope.get("/api/mail/config", async () => ({
      allowInsecure: options.allowInsecure,
      imapPorts: [...imapPorts].sort((a, b) => a - b),
      smtpPorts: [...smtpPorts].sort((a, b) => a - b),
    }));

    scope.get("/api/accounts", async (req) => ({ accounts: store.list(userId(req)) }));

    scope.post("/api/accounts", async (req, reply) => {
      const input = parseInput(req.body, true);
      if (!input.ok) return invalid(reply, input.field);
      const account = store.create(userId(req), input.value);
      return reply.code(201).send({ account });
    });

    scope.put("/api/accounts/:id", async (req, reply) => {
      const id = parseId((req.params as { id: string }).id);
      const stored = id ? store.get(userId(req), id) : undefined;
      if (!id || !stored) return reply.code(404).send({ error: "nao_encontrado" });
      const input = parseInput(req.body, false);
      if (!input.ok) return invalid(reply, input.field);
      if (!input.value.password && !sameConnectionTarget(stored, input.value)) return invalid(reply, "password_reuse");
      const account = store.update(userId(req), id, input.value);
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      return { account };
    });

    scope.delete("/api/accounts/:id", async (req, reply) => {
      const id = parseId((req.params as { id: string }).id);
      if (!id || !store.delete(userId(req), id)) return reply.code(404).send({ error: "nao_encontrado" });
      return { ok: true };
    });

    // Testa os dados do formulário antes de salvar. Na edição, senha vazia + id = usa a senha guardada,
    // desde que o destino (usuário, servidores, portas, segurança) seja o mesmo já salvo.
    scope.post("/api/accounts/test", async (req, reply) => {
      // Por usuário (não por sessão): abrir várias sessões não multiplica o limite.
      const wait = testCounter.hit(`user:${userId(req)}`);
      if (wait > 0) {
        reply.header("Retry-After", String(wait));
        return reply.code(429).send({
          error: "muitos_testes",
          message: `Muitos testes de conexão. Tente de novo em ${wait} s.`,
        });
      }
      const body = (req.body ?? {}) as Record<string, unknown>;
      const existingId = body.id === undefined || body.id === null ? null : parseId(body.id);
      const input = parseInput(body, existingId === null);
      if (!input.ok) return invalid(reply, input.field);
      let password = input.value.password;
      if (!password && existingId !== null) {
        const stored = store.getWithSecret(userId(req), existingId);
        if (!stored) return reply.code(404).send({ error: "nao_encontrado" });
        if (!sameConnectionTarget(stored, input.value)) return invalid(reply, "password_reuse");
        password = stored.password;
      }
      const candidate: MailAccountSecret = { id: existingId ?? 0, ...input.value, password, readOnly: false };
      return withSlots(req, reply, 2, async () => {
        const result = await testConnection(candidate, mail);
        return { ok: result.imap.ok && result.smtp.ok, ...result };
      });
    });

    scope.get("/api/accounts/:id/folders", async (req, reply) => {
      const account = loadAccount(req);
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      return withSlots(req, reply, 1, async () => ({ folders: await withImap(account, mail, listFolders) }));
    });

    scope.get("/api/accounts/:id/messages", async (req, reply) => {
      const account = loadAccount(req);
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      const q = req.query as Record<string, string | undefined>;
      const folder = q.folder ?? "INBOX";
      if (!folder || folder.length > MAX_FOLDER || /[\r\n\0]/.test(folder)) {
        return reply.code(400).send({ error: "dados_invalidos", field: "folder" });
      }
      const pageSize = Number(q.pageSize ?? DEFAULT_PAGE_SIZE);
      if (!Number.isInteger(pageSize) || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
        return reply.code(400).send({ error: "dados_invalidos", field: "pageSize" });
      }
      let before: number | undefined;
      if (q.before !== undefined) {
        before = Number(q.before);
        if (!Number.isInteger(before) || before < 1 || before > 0xffffffff) {
          return reply.code(400).send({ error: "dados_invalidos", field: "before" });
        }
      }
      const uidValidity = q.uidValidity;
      if (uidValidity !== undefined && !/^\d{1,20}$/.test(uidValidity)) {
        return reply.code(400).send({ error: "dados_invalidos", field: "uidValidity" });
      }
      const query = (q.q ?? "").trim();
      if (query.length > MAX_QUERY || /[\r\n\0]/.test(query)) {
        return reply.code(400).send({ error: "dados_invalidos", field: "q" });
      }
      return withSlots(req, reply, 1, () =>
        withImap(account, mail, (client) => listMessages(client, { folder, pageSize, before, query, uidValidity })),
      );
    });

    // Dados da mensagem (cabeçalhos, texto, anexos). Não altera nada: marcar como lida é um POST da tela.
    scope.get("/api/accounts/:id/messages/:uid", async (req, reply) => {
      const account = loadAccount(req);
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      const q = req.query as Record<string, string | undefined>;
      const ref = parseMessageRef((req.params as { uid: string }).uid, q.folder, q.uidValidity);
      if ("field" in ref) return reply.code(400).send({ error: "dados_invalidos", field: ref.field });
      return withSlots(req, reply, 1, async () => ({
        message: await withImap(account, mail, (client) =>
          readMessage(client, ref, {
            cache: parsedCache,
            key: parsedCacheKey(account.id, ref.folder, ref.uidValidity, ref.uid),
          }),
        ),
      }));
    });

    // Corpo HTML (já limpo) como documento próprio, carregado num iframe sandbox. A CSP desta resposta é a
    // única que libera imagens https (só com images=1); a CSP do painel continua sem imagens externas.
    scope.get("/api/accounts/:id/messages/:uid/body", async (req, reply) => {
      // Esta rota é carregada dentro do iframe: até os erros saem como página emoldurável, em pt-BR.
      const sendDocument = (status: number, html: string, images = false) =>
        reply
          .code(status)
          .header("Content-Type", "text/html; charset=utf-8")
          .header("Content-Security-Policy", bodyCsp(images))
          .header("X-Frame-Options", "SAMEORIGIN")
          .header("Cache-Control", "private, no-store")
          .send(bodyDocument(html));
      const fail = (status: number, message: string) =>
        sendDocument(status, `<p class="aviso">${escapeHtml(message)}</p>`);

      const account = loadAccount(req);
      if (!account) return fail(404, "Conta não encontrada.");
      const q = req.query as Record<string, string | undefined>;
      const ref = parseMessageRef((req.params as { uid: string }).uid, q.folder, q.uidValidity);
      if ("field" in ref) return fail(400, "Endereço do e-mail inválido.");
      const images = q.images === "1";
      const slot = { cache: parsedCache, key: parsedCacheKey(account.id, ref.folder, ref.uidValidity, ref.uid) };

      // Já analisada (o GET dos dados acabou de baixar): não abre outra conexão.
      const cached = parsedCache.get(slot.key);
      if (cached) {
        try {
          return sendDocument(200, bodyHtml(cached, images), images);
        } catch (err) {
          if (err instanceof MailError) return fail(ERROR_STATUS[err.code] ?? 502, err.userMessage);
          throw err;
        }
      }
      const release = slots.acquire(userId(req), 1);
      if (!release) return fail(429, "Muitas conexões de e-mail ao mesmo tempo. Tente de novo em instantes.");
      try {
        const html = await withImap(account, mail, (client) => readMessageBody(client, ref, images, slot));
        return sendDocument(200, html, images);
      } catch (err) {
        if (err instanceof MailError) return fail(ERROR_STATUS[err.code] ?? 502, err.userMessage);
        throw err;
      } finally {
        release();
      }
    });

    scope.post("/api/accounts/:id/messages/:uid/flags", async (req, reply) => {
      const account = loadAccount(req);
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      const body = (req.body ?? {}) as Record<string, unknown>;
      const ref = parseMessageRef((req.params as { uid: string }).uid, body.folder, body.uidValidity);
      if ("field" in ref) return reply.code(400).send({ error: "dados_invalidos", field: ref.field });
      const change: { seen?: boolean; flagged?: boolean } = {};
      for (const key of ["seen", "flagged"] as const) {
        const value = body[key];
        if (value === undefined) continue;
        if (typeof value !== "boolean") return reply.code(400).send({ error: "dados_invalidos", field: key });
        change[key] = value;
      }
      if (change.seen === undefined && change.flagged === undefined) {
        return reply.code(400).send({ error: "dados_invalidos", field: "flags" });
      }
      return withSlots(req, reply, 1, async () => {
        await withImap(account, mail, (client) => setFlags(client, ref, change));
        return { ok: true };
      });
    });

    // Exclusão: move para a Lixeira; sem Lixeira, 409 "confirmar_exclusao" até vir `permanent: true`.
    scope.post("/api/accounts/:id/messages/:uid/delete", async (req, reply) => {
      const account = loadAccount(req);
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      const body = (req.body ?? {}) as Record<string, unknown>;
      const ref = parseMessageRef((req.params as { uid: string }).uid, body.folder, body.uidValidity);
      if ("field" in ref) return reply.code(400).send({ error: "dados_invalidos", field: ref.field });
      if (body.permanent !== undefined && typeof body.permanent !== "boolean") {
        return reply.code(400).send({ error: "dados_invalidos", field: "permanent" });
      }
      const permanent = body.permanent === true;
      return withSlots(req, reply, 1, () => withImap(account, mail, (client) => deleteMessage(client, ref, permanent)));
    });

    // Download: sempre como arquivo (nunca exibido no navegador), tipo genérico e sem "sniffing".
    scope.get("/api/accounts/:id/messages/:uid/attachments/:part", async (req, reply) => {
      const account = loadAccount(req);
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      const params = req.params as { uid: string; part: string };
      const q = req.query as Record<string, string | undefined>;
      const ref = parseMessageRef(params.uid, q.folder, q.uidValidity);
      if ("field" in ref) return reply.code(400).send({ error: "dados_invalidos", field: ref.field });
      if (!/^\d{1,4}(\.\d{1,4}){0,15}$/.test(params.part)) {
        return reply.code(400).send({ error: "dados_invalidos", field: "part" });
      }
      return withSlots(req, reply, 1, async () => {
        const file = await withImap(account, mail, (client) => downloadAttachment(client, ref, params.part));
        reply.header("Content-Type", "application/octet-stream");
        reply.header("Content-Disposition", contentDisposition(file.filename));
        reply.header("Cache-Control", "private, no-store");
        return reply.send(file.content);
      });
    });

    // ---------- Escrita (W5) ----------

    // Anexo: corpo cru (application/octet-stream) gravado em fluxo direto no arquivo (sem guardar tudo em memória);
    // nome no cabeçalho X-Filename (codificado com encodeURIComponent). O Content-Length é obrigatório.
    scope.addContentTypeParser("application/octet-stream", (_req, payload, done) => done(null, payload));

    scope.post("/api/uploads", async (req, reply) => {
      const declared = Number(req.headers["content-length"]);
      if (!Number.isInteger(declared) || declared <= 0) {
        return reply.code(411).send({ error: "tamanho_obrigatorio", message: "Envie o tamanho do arquivo." });
      }
      if (declared > MAX_UPLOAD_BYTES || declared > uploads.remaining(userId(req))) {
        return reply.code(413).send({ error: "anexos_grandes", message: "Os anexos passam de 20 MB no total." });
      }
      let filename = "anexo";
      const rawName = req.headers["x-filename"];
      if (typeof rawName === "string") {
        try {
          filename = decodeURIComponent(rawName);
        } catch {
          return invalid(reply, "filename");
        }
      }
      const release = uploadSlots.tryAcquire(userId(req));
      if (!release) {
        reply.header("Retry-After", "2");
        return reply.code(429).send({ error: "muitos_uploads", message: "Aguarde os outros anexos terminarem de enviar." });
      }
      try {
        const upload = await uploads.addStream(
          userId(req),
          filename,
          String(req.headers["x-content-type"] ?? ""),
          declared,
          req.body as Readable,
        );
        return reply.code(201).send({ upload });
      } catch (err) {
        if (err instanceof UploadError) return reply.code(err.status).send({ error: err.code, message: err.userMessage });
        throw err;
      } finally {
        release();
      }
    });

    scope.delete("/api/uploads/:upload", async (req, reply) => {
      const id = (req.params as { upload: string }).upload;
      if (!/^[a-f0-9]{32}$/.test(id) || !(await uploads.remove(userId(req), id))) {
        return reply.code(404).send({ error: "nao_encontrado" });
      }
      return { ok: true };
    });

    // Preenche a tela de responder/encaminhar: destinatários, assunto e citação da original.
    scope.get("/api/accounts/:id/compose", async (req, reply) => {
      const account = loadAccount(req);
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      const q = req.query as Record<string, string | undefined>;
      const mode = q.mode as ComposeMode;
      if (mode !== "reply" && mode !== "replyAll" && mode !== "forward") return invalid(reply, "mode");
      const ref = parseMessageRef(q.uid, q.folder, q.uidValidity);
      if ("field" in ref) return reply.code(400).send({ error: "dados_invalidos", field: ref.field });
      return withSlots(req, reply, 1, async () => {
        const original = await withImap(account, mail, (client) => loadOriginal(client, ref));
        const attachments = original.attachments.map((a) => ({ part: a.part, filename: a.filename, size: a.size }));
        return { draft: prepareFromOriginal(mode, original.parsed, account.email, attachments) };
      });
    });

    scope.post("/api/accounts/:id/send", { bodyLimit: COMPOSE_BODY_LIMIT }, async (req, reply) => {
      const account = loadAccount(req);
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      if (account.readOnly) {
        return reply.code(409).send({
          error: "conta_somente_leitura",
          message:
            "O envio não está disponível para esta conta (somente leitura). Edite os servidores da conta e teste a conexão de novo.",
        });
      }
      const input = validateComposeInput(req.body, true);
      if (!input.ok) return invalid(reply, input.field);
      const v = input.value;
      const uid = userId(req);

      // Idempotência: a mesma composição (clientId) enviada de novo devolve o resultado anterior.
      const idemKey = v.clientId ? `${uid}:${v.clientId}` : null;
      if (idemKey) {
        const previous = sentResults.get(idemKey);
        if (previous?.pending) {
          return reply.code(409).send({ error: "envio_em_andamento", message: "Esta mensagem já está sendo enviada." });
        }
        if (previous) return (previous as { result: unknown }).result;
      }

      const files = uploads.resolve(uid, v.uploads);
      if (!files) return invalid(reply, "uploads");
      const recipients = v.to.length + v.cc.length + v.bcc.length;
      const sendQuota = sendCounter.reserve(`user:${uid}`, 1);
      const recipientQuota = sendQuota.wait > 0 ? sendQuota : recipientCounter.reserve(`user:${uid}`, recipients);
      if (sendQuota.wait > 0 || recipientQuota.wait > 0) {
        sendQuota.refund();
        reply.header("Retry-After", String(Math.max(sendQuota.wait, recipientQuota.wait)));
        return reply.code(429).send({
          error: "muitos_envios",
          message:
            `Limite de ${sendsPerHour} envios ou ${recipientsPerHour} destinatários por hora atingido. ` +
            "Tente de novo mais tarde.",
        });
      }
      if (idemKey) sentResults.set(idemKey, { pending: true, expires: now() + HOUR_MS });
      let delivered = false;
      let sentMessageId: string | null = null;
      try {
        // 2 conexões: IMAP (original, Enviados) + SMTP (envio).
        const response = await withSlots(req, reply, 2, () =>
          withImap(account, mail, async (client) => {
            const attachments: OutgoingAttachment[] = files.map((f) => ({
              filename: f.filename,
              contentType: f.contentType,
              path: f.path,
            }));
            let total = files.reduce((sum, f) => sum + f.size, 0);
            let inReplyTo: string | null = null;
            let references: string[] = [];
            if (v.original) {
              const original = await loadOriginal(client, v.original);
              if (v.mode === "reply" || v.mode === "replyAll") {
                inReplyTo = original.messageId;
                references = original.messageId ? [...original.references, original.messageId] : original.references;
              }
              if (v.forwardAttachments) {
                for (const a of original.attachments) {
                  if (a.size !== null && total + a.size > MAX_TOTAL_ATTACHMENTS * 1.4) throw tooBig();
                  const file = await downloadAttachment(client, v.original, a.part);
                  total += file.content.length;
                  if (total > MAX_TOTAL_ATTACHMENTS) throw tooBig();
                  attachments.push({ filename: file.filename, contentType: a.contentType, content: file.content });
                }
              }
            }
            if (total > MAX_TOTAL_ATTACHMENTS) throw tooBig();
            const messageId = v.clientId ? messageIdFor(v.clientId, account.email) : undefined;
            const built = await buildMessage(buildMailOptions(account, v, { inReplyTo, references, attachments, messageId }));
            await sendRaw(account, built, mail);
            delivered = true;
            sentMessageId = built.messageId;
            const sent = await afterSend(client, account, built, v);
            for (const f of files) await uploads.remove(uid, f.id);
            return { ok: true as const, messageId: built.messageId, sent };
          }),
        );
        if (delivered && idemKey && !reply.sent) sentResults.set(idemKey, { result: response, expires: now() + IDEMPOTENCY_TTL_MS });
        return response;
      } finally {
        if (delivered) {
          // Enviada, mas algo falhou depois (ex.: IMAP): não deixa o clientId preso em "pending".
          if (idemKey && sentResults.get(idemKey)?.pending) {
            sentResults.set(idemKey, {
              result: { ok: true, messageId: sentMessageId, sent: { saved: false, folder: null, byServer: false } },
              expires: now() + IDEMPOTENCY_TTL_MS,
            });
          }
        } else {
          // Não chegou a ser enviada: devolve a cota e libera o clientId para tentar de novo.
          sendQuota.refund();
          recipientQuota.refund();
          if (idemKey) sentResults.delete(idemKey);
        }
        pruneSentResults();
      }
    });

    scope.post("/api/accounts/:id/drafts", { bodyLimit: COMPOSE_BODY_LIMIT }, async (req, reply) => {
      const account = loadAccount(req);
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      const input = validateComposeInput(req.body, false);
      if (!input.ok) return invalid(reply, input.field);
      const files = uploads.resolve(userId(req), input.value.uploads);
      if (!files) return invalid(reply, "uploads");
      const v = input.value;
      return withSlots(req, reply, 1, () =>
        withImap(account, mail, async (client) => {
          let inReplyTo: string | null = null;
          let references: string[] = [];
          if (v.original && (v.mode === "reply" || v.mode === "replyAll")) {
            const original = await loadOriginal(client, v.original);
            inReplyTo = original.messageId;
            references = original.messageId ? [...original.references, original.messageId] : original.references;
          }
          const attachments = files.map((f) => ({ filename: f.filename, contentType: f.contentType, path: f.path }));
          const messageId = v.clientId ? messageIdFor(v.clientId, account.email) : undefined;
          const built = await buildMessage(buildMailOptions(account, v, { inReplyTo, references, attachments, messageId }));
          const draft = await saveDraft(client, built, v.draft);
          return { ok: true, draft };
        }),
      );
    });

    function loadAccount(req: FastifyRequest): MailAccountSecret | undefined {
      const id = parseId((req.params as { id: string }).id);
      return id ? store.getWithSecret(userId(req), id) : undefined;
    }
  });

  return { slots, parsedCache };
}

/** O que as rotas de IA reaproveitam das rotas de e-mail: vagas de conexão e cache de mensagens analisadas. */
export interface MailRuntime {
  slots: ConnectionSlots;
  parsedCache: ParsedCache;
}
