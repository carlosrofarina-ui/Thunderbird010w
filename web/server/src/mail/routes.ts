import type { FastifyInstance, FastifyReply, FastifyRequest } from "fastify";
import { AccountStore, validateAccountInput, type MailAccountSecret } from "./accounts.js";
import { listFolders, listMessages, MailError, testConnection, withImap, type MailOptions } from "./client.js";
import { PRESETS } from "./presets.js";

const DEFAULT_PAGE_SIZE = 50;
const MAX_PAGE_SIZE = 100;
const MAX_QUERY = 200;
const MAX_FOLDER = 512;

const FIELD_MESSAGES: Record<string, string> = {
  email: "Informe um e-mail válido.",
  label: "Nome da conta muito longo.",
  username: "Usuário muito longo.",
  password: "Informe a senha.",
  imap: "Confira o servidor IMAP (endereço, porta e segurança).",
  smtp: "Confira o servidor SMTP (endereço, porta e segurança).",
  security: "Conexão sem criptografia não é permitida. Use SSL/TLS ou STARTTLS.",
};

export function registerMailRoutes(app: FastifyInstance, store: AccountStore, mail: MailOptions): void {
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

  /** Valida o corpo e aplica a regra "sem criptografia só em teste". */
  const parseInput = (body: unknown, requirePassword: boolean) => {
    const result = validateAccountInput(body, requirePassword);
    if (!result.ok) return result;
    if (!mail.allowPrivateHosts && (result.value.imap.security === "none" || result.value.smtp.security === "none")) {
      return { ok: false as const, field: "security" };
    }
    return result;
  };

  const mailFailure = (reply: FastifyReply, err: unknown) => {
    if (err instanceof MailError) {
      return reply.code(502).send({ error: err.code, message: err.userMessage });
    }
    throw err;
  };

  app.register(async (scope) => {
    scope.addHook("preHandler", requireSession);

    scope.get("/api/mail/presets", async () => ({ presets: PRESETS }));

    scope.get("/api/accounts", async (req) => ({ accounts: store.list(userId(req)) }));

    scope.post("/api/accounts", async (req, reply) => {
      const input = parseInput(req.body, true);
      if (!input.ok) return invalid(reply, input.field);
      const account = store.create(userId(req), input.value);
      return reply.code(201).send({ account });
    });

    scope.put("/api/accounts/:id", async (req, reply) => {
      const id = parseId((req.params as { id: string }).id);
      if (!id) return reply.code(404).send({ error: "nao_encontrado" });
      const input = parseInput(req.body, false);
      if (!input.ok) return invalid(reply, input.field);
      const account = store.update(userId(req), id, input.value);
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      return { account };
    });

    scope.delete("/api/accounts/:id", async (req, reply) => {
      const id = parseId((req.params as { id: string }).id);
      if (!id || !store.delete(userId(req), id)) return reply.code(404).send({ error: "nao_encontrado" });
      return { ok: true };
    });

    // Testa os dados do formulário antes de salvar. Na edição, senha vazia + id = usa a senha guardada.
    scope.post("/api/accounts/test", async (req, reply) => {
      const body = (req.body ?? {}) as Record<string, unknown>;
      const existingId = body.id === undefined || body.id === null ? null : parseId(body.id);
      const input = parseInput(body, existingId === null);
      if (!input.ok) return invalid(reply, input.field);
      let password = input.value.password;
      if (!password && existingId !== null) {
        const stored = store.getWithSecret(userId(req), existingId);
        if (!stored) return reply.code(404).send({ error: "nao_encontrado" });
        password = stored.password;
      }
      const candidate: MailAccountSecret = { id: existingId ?? 0, ...input.value, password };
      const result = await testConnection(candidate, mail);
      return { ok: result.imap.ok && result.smtp.ok, ...result };
    });

    scope.get("/api/accounts/:id/folders", async (req, reply) => {
      const account = loadAccount(req);
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      try {
        return { folders: await withImap(account, mail, listFolders) };
      } catch (err) {
        return mailFailure(reply, err);
      }
    });

    scope.get("/api/accounts/:id/messages", async (req, reply) => {
      const account = loadAccount(req);
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      const q = req.query as Record<string, string | undefined>;
      const folder = q.folder ?? "INBOX";
      if (!folder || folder.length > MAX_FOLDER || /[\r\n\0]/.test(folder)) {
        return reply.code(400).send({ error: "dados_invalidos", field: "folder" });
      }
      const page = Number(q.page ?? 0);
      const pageSize = Number(q.pageSize ?? DEFAULT_PAGE_SIZE);
      if (!Number.isInteger(page) || page < 0 || !Number.isInteger(pageSize) || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
        return reply.code(400).send({ error: "dados_invalidos", field: "page" });
      }
      const query = (q.q ?? "").trim();
      if (query.length > MAX_QUERY || /[\r\n\0]/.test(query)) {
        return reply.code(400).send({ error: "dados_invalidos", field: "q" });
      }
      try {
        return await withImap(account, mail, (client) => listMessages(client, folder, page, pageSize, query));
      } catch (err) {
        return mailFailure(reply, err);
      }
    });

    function loadAccount(req: FastifyRequest): MailAccountSecret | undefined {
      const id = parseId((req.params as { id: string }).id);
      return id ? store.getWithSecret(userId(req), id) : undefined;
    }
  });
}
