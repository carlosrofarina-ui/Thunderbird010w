/** Endereço fixo da OpenRouter. Nenhuma configuração de usuário muda o destino (a chave só sai para este host). */
export const OPENROUTER_URL = "https://openrouter.ai/api/v1/chat/completions";
export const AI_TIMEOUT_MS = 30_000;
/** Maior resposta aceita do provedor (texto). */
const MAX_RESPONSE_CHARS = 1_000_000;
/** Maior texto devolvido ao navegador. */
export const MAX_OUTPUT_CHARS = 8_000;

export class AiError extends Error {
  constructor(
    public readonly code: string,
    public readonly status: number,
    public readonly userMessage: string,
  ) {
    super(code);
  }
}

export interface AiClientOptions {
  /** Só os testes trocam o fetch e o endereço (via AppDeps); em produção valem o fetch global e OPENROUTER_URL. */
  fetch?: typeof fetch;
  url?: string;
  timeoutMs?: number;
}

export interface ChatRequest {
  apiKey: string;
  model: string;
  system: string;
  user: string;
  maxTokens: number;
}

/** Remove caracteres de controle (menos \n e \t) e os que escondem ou invertem texto (zero-width, bidi). */
export function cleanText(text: string): string {
  return (
    text
      // eslint-disable-next-line no-control-regex -- remover caracteres de controle é o objetivo
      .replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f-\u009f]/g, "")
      .replace(/[\u200b-\u200f\u202a-\u202e\u2060-\u2064\u2066-\u2069\ufeff]/g, "")
      .replace(/\r\n?/g, "\n")
  );
}

/** Saída da IA para a tela: texto puro, sem controle, sem excesso de linhas em branco, com tamanho limitado. */
export function cleanOutput(text: string): string {
  return cleanText(text).replace(/\n{3,}/g, "\n\n").trim().slice(0, MAX_OUTPUT_CHARS);
}

export class OpenRouterClient {
  private readonly fetchFn: typeof fetch;
  private readonly url: string;
  private readonly timeoutMs: number;

  constructor(options: AiClientOptions = {}) {
    this.fetchFn = options.fetch ?? fetch;
    this.url = options.url ?? OPENROUTER_URL;
    this.timeoutMs = options.timeoutMs ?? AI_TIMEOUT_MS;
  }

  /** Uma chamada de chat; devolve o texto já limpo. Erros viram AiError com mensagem em pt-BR (sem a chave). */
  async complete(req: ChatRequest): Promise<string> {
    let res: Response;
    try {
      res = await this.fetchFn(this.url, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${req.apiKey}`,
          "Content-Type": "application/json",
          "X-Title": "MandAI Web",
        },
        body: JSON.stringify({
          model: req.model,
          messages: [
            { role: "system", content: req.system },
            { role: "user", content: req.user },
          ],
          max_tokens: req.maxTokens,
          temperature: 0.3,
          stream: false,
        }),
        // Um redirecionamento levaria o cabeçalho com a chave para outro lugar.
        redirect: "error",
        signal: AbortSignal.timeout(this.timeoutMs),
      });
    } catch (err) {
      const name = (err as { name?: string } | null)?.name;
      if (name === "TimeoutError" || name === "AbortError") {
        throw new AiError("ia_demorou", 504, "A IA demorou demais para responder. Tente de novo.");
      }
      throw new AiError("ia_indisponivel", 502, "Não foi possível falar com a OpenRouter. Tente de novo em instantes.");
    }

    let raw: string;
    try {
      raw = await res.text();
    } catch {
      throw new AiError("ia_indisponivel", 502, "A resposta da OpenRouter foi interrompida. Tente de novo.");
    }
    if (!res.ok) throw httpError(res.status);
    if (raw.length > MAX_RESPONSE_CHARS) throw new AiError("ia_resposta_invalida", 502, "A OpenRouter devolveu uma resposta inválida.");

    let content: unknown;
    try {
      const data = JSON.parse(raw) as { choices?: { message?: { content?: unknown } }[] };
      content = data.choices?.[0]?.message?.content;
    } catch {
      throw new AiError("ia_resposta_invalida", 502, "A OpenRouter devolveu uma resposta inválida.");
    }
    const text = typeof content === "string" ? cleanOutput(content) : "";
    if (!text) throw new AiError("ia_resposta_vazia", 502, "A IA não devolveu texto. Tente de novo ou troque o modelo.");
    return text;
  }
}

function httpError(status: number): AiError {
  if (status === 401 || status === 403) {
    return new AiError("ia_chave_recusada", 502, "A OpenRouter recusou a chave. Confira a chave em Configurar IA.");
  }
  if (status === 402) {
    return new AiError("ia_sem_creditos", 502, "Sua conta da OpenRouter está sem créditos para este modelo.");
  }
  if (status === 429) {
    return new AiError("ia_limite_provedor", 502, "A OpenRouter pediu para esperar. Tente de novo em instantes.");
  }
  if (status === 400 || status === 404) {
    return new AiError("ia_modelo_invalido", 502, "A OpenRouter não aceitou o modelo ou o pedido. Confira o modelo em Configurar IA.");
  }
  return new AiError("ia_indisponivel", 502, "A OpenRouter está indisponível agora. Tente de novo em instantes.");
}
