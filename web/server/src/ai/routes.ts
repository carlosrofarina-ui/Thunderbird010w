import type { FastifyInstance, FastifyReply, FastifyRequest } from "fastify";
import type { AccountStore, MailAccountSecret } from "../mail/accounts.js";
import type { MessageRef } from "../mail/read.js";
import { MailError, withImap, type MailOptions } from "../mail/client.js";
import { parsedCacheKey } from "../mail/cache.js";
import { QuotaWindow, Semaphore } from "../mail/limits.js";
import { readMessageForAi, readUnreadForDigest, type MessageForAi, type UnreadDigestSources } from "./source.js";
import { ERROR_STATUS, parseMessageRef, type MailRuntime } from "../mail/routes.js";
import { AiError, OpenRouterClient, type AiClientOptions } from "./openrouter.js";
import {
  DEFAULT_TIME_ZONE,
  digestInput,
  localTimeContext,
  MAX_TOKENS,
  parseDigest,
  singleInput,
  systemFor,
  validTimeZone,
} from "./prompts.js";
import { AiStore, validApiKey, validModel } from "./store.js";

/** 30 chamadas de IA a cada 10 minutos por usuário, no máximo 2 ao mesmo tempo (8 no servidor todo). */
export const AI_CALLS_PER_WINDOW = 30;
export const AI_WINDOW_MS = 10 * 60_000;
export const AI_CONCURRENCY = 2;
export const AI_MAIL_FAILURES_PER_WINDOW = 30;
/** O resumo dos não lidos manda muito texto: mais tempo que os 30 s dos outros pedidos. */
const DIGEST_TIMEOUT_MS = 60_000;
const AI_GLOBAL_CONCURRENCY = 8;
const DIGEST_SIZES = new Set([5, 10, 20]);
const DIGEST_FOLDER = "INBOX";

export interface AiSource {
  message(account: MailAccountSecret, ref: MessageRef): Promise<MessageForAi>;
  digest(account: MailAccountSecret, folder: string, count: number): Promise<UnreadDigestSources>;
}

export interface AiRouteOptions {
  mail: MailOptions;
  runtime: MailRuntime;
  /** Só os testes trocam o fetch/endereço da OpenRouter (por AppDeps, nunca por variável de ambiente). */
  client?: AiClientOptions;
  /** Leitura do e-mail (os testes sem GreenMail injetam uma falsa). Padrão: IMAP real. */
  source?: AiSource;
  callsPerWindow?: number;
  /** Falhas de e-mail por usuário na janela: devolvem a cota de IA, mas têm teto próprio. */
  mailFailuresPerWindow?: number;
  windowMs?: number;
  concurrency?: number;
  now?: () => number;
}

const SETTINGS_MESSAGES: Record<string, string> = {
  apiKey: "Chave inválida. Cole a chave da OpenRouter inteira, sem espaços.",
  model: "Modelo inválido. Use um nome como openrouter/auto ou anthropic/claude-sonnet-4.5.",
  missing_key: "Informe a chave da OpenRouter.",
};

export function registerAiRoutes(app: FastifyInstance, accounts: AccountStore, store: AiStore, options: AiRouteOptions): void {
  const client = new OpenRouterClient(options.client);
  const now = options.now ?? Date.now;
  const quota = new QuotaWindow(options.callsPerWindow ?? AI_CALLS_PER_WINDOW, options.windowMs ?? AI_WINDOW_MS, now);
  const concurrent = new Semaphore(options.concurrency ?? AI_CONCURRENCY, AI_GLOBAL_CONCURRENCY);
  const { mail, runtime } = options;
  // As cotas ficam em memória: reiniciar o servidor zera as janelas.
  const failures = new QuotaWindow(
    options.mailFailuresPerWindow ?? AI_MAIL_FAILURES_PER_WINDOW,
    options.windowMs ?? AI_WINDOW_MS,
    now,
  );
  const source: AiSource = options.source ?? {
    message: (account, ref) =>
      withImap(account, mail, (imap) =>
        readMessageForAi(imap, ref, {
          cache: runtime.parsedCache,
          key: parsedCacheKey(account.id, ref.folder, ref.uidValidity, ref.uid),
        }),
      ),
    digest: (account, folder, count) =>
      withImap(account, mail, (imap) => readUnreadForDigest(imap, folder, count, account.id, runtime.parsedCache)),
  };

  const userId = (req: FastifyRequest) => req.session!.user.id;
  const invalid = (reply: FastifyReply, field: string) =>
    reply.code(400).send({ error: "dados_invalidos", field, message: SETTINGS_MESSAGES[field] ?? "Dados inválidos." });

  app.register(async (scope) => {
    scope.addHook("preHandler", async (req, reply) => {
      if (!req.session) return reply.code(401).send({ error: "nao_autenticado" });
    });

    // ---- Configuração (a chave nunca volta: só "configurada" e os 4 últimos caracteres) ----

    scope.get("/api/ai/settings", async (req) => store.getPublic(userId(req)));

    scope.put("/api/ai/settings", async (req, reply) => {
      const body = (req.body ?? {}) as Record<string, unknown>;
      const input: { apiKey?: string; model?: string } = {};
      if (body.apiKey !== undefined && body.apiKey !== "") {
        const key = typeof body.apiKey === "string" ? body.apiKey.trim() : body.apiKey;
        if (!validApiKey(key)) return invalid(reply, "apiKey");
        input.apiKey = key;
      }
      if (body.model !== undefined && body.model !== "") {
        const model = typeof body.model === "string" ? body.model.trim() : body.model;
        if (!validModel(model)) return invalid(reply, "model");
        input.model = model;
      }
      if (!store.save(userId(req), input)) return invalid(reply, "missing_key");
      return store.getPublic(userId(req));
    });

    scope.delete("/api/ai/settings", async (req) => {
      store.delete(userId(req));
      return store.getPublic(userId(req));
    });

    // ---- Resumir, sugerir resposta, o que fazer ----

    const single = (kind: "summary" | "reply" | "actions") => async (req: FastifyRequest, reply: FastifyReply) => {
      const account = accounts.getWithSecret(userId(req), Number((req.params as { id: string }).id));
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      const body = (req.body ?? {}) as Record<string, unknown>;
      const ref = parseMessageRef((req.params as { uid: string }).uid, body.folder, body.uidValidity);
      if ("field" in ref) return reply.code(400).send({ error: "dados_invalidos", field: ref.field });
      const timeZone = validTimeZone(body.timeZone) ? body.timeZone : DEFAULT_TIME_ZONE;

      return runAi(req, reply, async (secret) => {
        const message = await withMailSlot(req, () => source.message(account, ref));
        const extra = kind === "reply" ? localTimeContext(new Date(now()), timeZone) : undefined;
        const input = singleInput(message, extra);
        const text = await client.complete({
          apiKey: secret.apiKey,
          model: secret.model,
          system: systemFor(kind, input.id),
          user: input.user,
          maxTokens: MAX_TOKENS[kind],
        });
        return { text };
      });
    };

    scope.post("/api/accounts/:id/messages/:uid/ai/summary", single("summary"));
    scope.post("/api/accounts/:id/messages/:uid/ai/reply", single("reply"));
    scope.post("/api/accounts/:id/messages/:uid/ai/actions", single("actions"));

    // ---- AssistAI: resumo dos últimos 5/10/20 não lidos da Caixa de entrada (uma chamada de IA só) ----

    scope.post("/api/accounts/:id/ai/digest", async (req, reply) => {
      const account = accounts.getWithSecret(userId(req), Number((req.params as { id: string }).id));
      if (!account) return reply.code(404).send({ error: "nao_encontrado" });
      const count = Number(((req.body ?? {}) as Record<string, unknown>).count);
      if (!DIGEST_SIZES.has(count)) return reply.code(400).send({ error: "dados_invalidos", field: "count" });

      return runAi(req, reply, async (secret) => {
        const sources = await withMailSlot(req, () => source.digest(account, DIGEST_FOLDER, count));
        if (sources.messages.length === 0) {
          return { items: [], totalUnread: sources.totalUnread, folder: DIGEST_FOLDER, uidValidity: sources.uidValidity };
        }
        const input = digestInput(sources.messages);
        const output = await client.complete({
          apiKey: secret.apiKey,
          model: secret.model,
          system: systemFor("digest", input.id),
          user: input.user,
          maxTokens: MAX_TOKENS.digest,
          timeoutMs: DIGEST_TIMEOUT_MS,
        });
        const summaries = parseDigest(output, sources.messages.length);
        return {
          items: sources.messages.map((m, i) => ({
            uid: m.uid,
            subject: m.subject,
            from: m.from,
            date: m.date,
            summary: summaries.get(i + 1) || "Sem resumo disponível.",
          })),
          totalUnread: sources.totalUnread,
          folder: DIGEST_FOLDER,
          uidValidity: sources.uidValidity,
        };
      });
    });

    /** Abre a conexão IMAP só enquanto lê o e-mail (não segura a vaga durante a espera da IA). */
    async function withMailSlot<T>(req: FastifyRequest, fn: () => Promise<T>): Promise<T> {
      const release = runtime.slots.acquire(userId(req), 1);
      if (!release) throw new MailError("muitas_conexoes", "Muitas conexões de e-mail ao mesmo tempo. Aguarde um instante e tente de novo.");
      try {
        return await fn();
      } finally {
        release();
      }
    }

    /**
     * Regras comuns: chave configurada, cota (30 por 10 min), no máximo 2 ao mesmo tempo. A cota volta se a
     * chamada falhou antes de chegar à OpenRouter (ex.: e-mail não encontrado).
     */
    async function runAi(
      req: FastifyRequest,
      reply: FastifyReply,
      fn: (secret: { apiKey: string; model: string }) => Promise<unknown>,
    ) {
      const secret = store.getSecret(userId(req));
      if (!secret) {
        return reply.code(409).send({
          error: "ia_nao_configurada",
          message: "Configure sua chave da OpenRouter em Configurar IA para usar os recursos de IA.",
        });
      }
      // Falhas de e-mail devolvem a cota de IA, então têm teto próprio (senão dariam pedidos grátis sem fim).
      const failure = failures.reserve(`user:${userId(req)}`);
      if (failure.wait > 0) {
        reply.header("Retry-After", String(failure.wait));
        return reply.code(429).send({
          error: "ia_limite",
          message: `Muitos pedidos com falha. Tente de novo em ${Math.ceil(failure.wait / 60)} min.`,
        });
      }
      const reserved = quota.reserve(`user:${userId(req)}`);
      if (reserved.wait > 0) {
        failure.refund();
        reply.header("Retry-After", String(reserved.wait));
        return reply.code(429).send({
          error: "ia_limite",
          message: `Limite de uso da IA atingido (${options.callsPerWindow ?? AI_CALLS_PER_WINDOW} a cada 10 minutos). Tente de novo em ${Math.ceil(reserved.wait / 60)} min.`,
        });
      }
      const release = concurrent.tryAcquire(userId(req));
      if (!release) {
        reserved.refund();
        failure.refund();
        reply.header("Retry-After", "2");
        return reply.code(429).send({
          error: "ia_ocupada",
          message: "A IA já está processando outros pedidos seus. Aguarde terminar e tente de novo.",
        });
      }
      try {
        const result = await fn(secret);
        failure.refund();
        return result;
      } catch (err) {
        if (err instanceof AiError) {
          failure.refund();
          // Tempo esgotado: o provedor não respondeu, a cota volta.
          if (err.code === "ia_demorou") reserved.refund();
          return reply.code(err.status).send({ error: err.code, message: err.userMessage });
        }
        if (err instanceof MailError) {
          // Erro de e-mail = falhou antes de chegar à OpenRouter: a cota volta.
          reserved.refund();
          const status = err.code === "muitas_conexoes" ? 429 : (ERROR_STATUS[err.code] ?? 502);
          return reply.code(status).send({ error: err.code, message: err.userMessage });
        }
        throw err;
      } finally {
        release();
      }
    }
  });
}
