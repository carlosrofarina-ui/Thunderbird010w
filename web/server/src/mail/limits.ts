/**
 * Limites das rotas de e-mail: evita que uma sessão use o servidor para abrir conexões em massa
 * (varredura de portas/hosts, força bruta em servidores de terceiros, esgotar sockets).
 */

export interface MailLimitConfig {
  /** Conexões IMAP/SMTP simultâneas por usuário. */
  perUser: number;
  /** Conexões IMAP/SMTP simultâneas no servidor inteiro. */
  global: number;
  /** Testes de conexão por sessão a cada `testWindowMs`. */
  testsPerWindow: number;
  testWindowMs: number;
}

export const DEFAULT_MAIL_LIMITS: MailLimitConfig = { perUser: 4, global: 32, testsPerWindow: 10, testWindowMs: 60_000 };

export class ConnectionSlots {
  private total = 0;
  private readonly byUser = new Map<number, number>();

  constructor(private readonly config: Pick<MailLimitConfig, "perUser" | "global">) {}

  /** Reserva `count` conexões. Devolve a função de liberar, ou null se passar do limite. */
  acquire(userId: number, count = 1): (() => void) | null {
    const used = this.byUser.get(userId) ?? 0;
    if (used + count > this.config.perUser || this.total + count > this.config.global) return null;
    this.byUser.set(userId, used + count);
    this.total += count;
    let released = false;
    return () => {
      if (released) return;
      released = true;
      this.total -= count;
      const left = (this.byUser.get(userId) ?? count) - count;
      if (left <= 0) this.byUser.delete(userId);
      else this.byUser.set(userId, left);
    };
  }
}

/** Janela fixa por chave (ex.: por sessão). */
export class WindowCounter {
  private readonly hits = new Map<string, { start: number; count: number }>();

  constructor(
    private readonly max: number,
    private readonly windowMs: number,
    private readonly now: () => number = Date.now,
  ) {}

  /** Conta um uso. Devolve 0 se permitido, ou os segundos até liberar. */
  hit(key: string): number {
    const t = this.now();
    if (this.hits.size > 10_000) {
      for (const [k, v] of this.hits) if (t - v.start >= this.windowMs) this.hits.delete(k);
    }
    const entry = this.hits.get(key);
    if (!entry || t - entry.start >= this.windowMs) {
      this.hits.set(key, { start: t, count: 1 });
      return 0;
    }
    if (entry.count >= this.max) return Math.max(1, Math.ceil((entry.start + this.windowMs - t) / 1000));
    entry.count += 1;
    return 0;
  }
}
