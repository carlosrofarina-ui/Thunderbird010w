import type { ParsedMessage } from "./read.js";

/**
 * Cache curto das mensagens já analisadas. Abrir um e-mail faz até três pedidos seguidos (dados, corpo e,
 * se pedir, corpo com imagens); sem o cache cada um baixaria e analisaria a mensagem de novo.
 * O conteúdo de um UID nunca muda enquanto o UIDVALIDITY é o mesmo, então a chave inclui os dois.
 * Fica só em memória, por pouco tempo e com teto de entradas e de tamanho.
 */
export interface ParsedCacheConfig {
  ttlMs: number;
  maxEntries: number;
  maxBytes: number;
}

export const DEFAULT_PARSED_CACHE: ParsedCacheConfig = { ttlMs: 60_000, maxEntries: 20, maxBytes: 8 * 1024 * 1024 };

interface Entry {
  value: ParsedMessage;
  size: number;
  expires: number;
}

/** Tamanho aproximado em memória (strings JS: 2 bytes por caractere). */
export function parsedSize(p: ParsedMessage): number {
  let chars = p.subject.length + p.text.length + (p.html?.length ?? 0);
  for (const [k, v] of p.inlineImages) chars += k.length + v.length;
  for (const a of [...p.to, ...p.cc, ...p.replyTo, ...(p.from ? [p.from] : [])]) chars += a.name.length + a.address.length;
  return chars * 2;
}

export function parsedCacheKey(accountId: number, folder: string, uidValidity: string, uid: number): string {
  return JSON.stringify([accountId, folder, uidValidity, uid]);
}

export class ParsedCache {
  private readonly entries = new Map<string, Entry>();
  private total = 0;

  constructor(
    private readonly config: ParsedCacheConfig = DEFAULT_PARSED_CACHE,
    private readonly now: () => number = Date.now,
  ) {}

  get(key: string): ParsedMessage | undefined {
    const entry = this.entries.get(key);
    if (!entry) return undefined;
    if (entry.expires <= this.now()) {
      this.remove(key);
      return undefined;
    }
    // Usado agora: vai para o fim (o mais antigo sai primeiro quando enche).
    this.entries.delete(key);
    this.entries.set(key, entry);
    return entry.value;
  }

  set(key: string, value: ParsedMessage): void {
    const size = parsedSize(value);
    this.remove(key);
    if (size > this.config.maxBytes) return;
    this.entries.set(key, { value, size, expires: this.now() + this.config.ttlMs });
    this.total += size;
    // Tira as mais antigas até caber (a recém-colocada é a última e cabe sozinha).
    for (const k of [...this.entries.keys()]) {
      if (this.entries.size <= this.config.maxEntries && this.total <= this.config.maxBytes) break;
      this.remove(k);
    }
  }

  get size(): number {
    return this.entries.size;
  }

  get bytes(): number {
    return this.total;
  }

  private remove(key: string): void {
    const entry = this.entries.get(key);
    if (!entry) return;
    this.total -= entry.size;
    this.entries.delete(key);
  }
}
