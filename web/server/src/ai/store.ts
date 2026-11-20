import type { Db } from "../db.js";
import type { SecretBox } from "../crypto.js";

/** Mesmo modelo padrão do app Android (feature/ai: AiSettings.DEFAULT_MODEL). */
export const DEFAULT_AI_MODEL = "openrouter/auto";

const MODEL_PATTERN = /^[A-Za-z0-9][A-Za-z0-9._:~/-]{0,99}$/;
const KEY_PATTERN = /^[\x21-\x7e]{20,300}$/;

export interface AiSettingsPublic {
  configured: boolean;
  /** Últimos 4 caracteres da chave (só para o usuário reconhecer qual é). Nunca a chave inteira. */
  last4: string | null;
  model: string;
  defaultModel: string;
}

export interface AiSettingsSecret {
  apiKey: string;
  model: string;
}

interface Row {
  user_id: number;
  api_key_enc: string;
  key_last4: string;
  model: string;
}

export const aad = (userId: number) => `ai-key:${userId}`;

export function validModel(model: unknown): model is string {
  return typeof model === "string" && MODEL_PATTERN.test(model);
}

export function validApiKey(key: unknown): key is string {
  return typeof key === "string" && KEY_PATTERN.test(key);
}

export class AiStore {
  constructor(
    private readonly db: Db,
    private readonly box: SecretBox,
    private readonly now: () => number = Date.now,
  ) {}

  private row(userId: number): Row | undefined {
    return this.db.prepare("SELECT * FROM ai_settings WHERE user_id = ?").get(userId) as Row | undefined;
  }

  getPublic(userId: number): AiSettingsPublic {
    const row = this.row(userId);
    return {
      configured: row !== undefined,
      last4: row?.key_last4 ?? null,
      model: row?.model ?? DEFAULT_AI_MODEL,
      defaultModel: DEFAULT_AI_MODEL,
    };
  }

  /** Chave decifrada. Só para chamar a OpenRouter; nunca devolva isso pela API. */
  getSecret(userId: number): AiSettingsSecret | undefined {
    const row = this.row(userId);
    if (!row) return undefined;
    return { apiKey: this.box.decrypt(row.api_key_enc, aad(userId)), model: row.model };
  }

  /** Salva chave e/ou modelo. Sem chave guardada, a chave é obrigatória (devolve false se faltou). */
  save(userId: number, input: { apiKey?: string; model?: string }): boolean {
    const existing = this.row(userId);
    if (!existing && !input.apiKey) return false;
    const model = input.model ?? existing?.model ?? DEFAULT_AI_MODEL;
    if (input.apiKey) {
      this.db
        .prepare(
          `INSERT INTO ai_settings (user_id, api_key_enc, key_last4, model, updated_at) VALUES (?, ?, ?, ?, ?)
           ON CONFLICT(user_id) DO UPDATE SET api_key_enc = excluded.api_key_enc, key_last4 = excluded.key_last4,
             model = excluded.model, updated_at = excluded.updated_at`,
        )
        .run(userId, this.box.encrypt(input.apiKey, aad(userId)), input.apiKey.slice(-4), model, this.now());
    } else {
      this.db.prepare("UPDATE ai_settings SET model = ?, updated_at = ? WHERE user_id = ?").run(model, this.now(), userId);
    }
    return true;
  }

  delete(userId: number): boolean {
    return this.db.prepare("DELETE FROM ai_settings WHERE user_id = ?").run(userId).changes > 0;
  }
}
