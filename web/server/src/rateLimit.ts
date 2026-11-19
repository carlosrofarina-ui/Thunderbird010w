export interface RateLimitOptions {
  /** Erros dentro da janela que bloqueiam IP e IP+usuário. */
  maxFailures: number;
  windowMs: number;
  lockMs: number;
  /** A partir de quantos erros o usuário (em qualquer IP) passa a ter atraso progressivo. */
  userDelayAfter: number;
  userDelayBaseMs: number;
  userDelayMaxMs: number;
  /** Máximo de chaves guardadas em memória. */
  maxEntries: number;
}

export const DEFAULT_RATE_LIMIT: RateLimitOptions = {
  maxFailures: 5,
  windowMs: 15 * 60_000,
  lockMs: 15 * 60_000,
  userDelayAfter: 5,
  userDelayBaseMs: 1_000,
  userDelayMaxMs: 30_000,
  maxEntries: 10_000,
};

interface Entry {
  failures: number;
  firstAt: number;
  lockedUntil: number;
}

export type Attempt =
  | { allowed: false; retryAfterSeconds: number }
  | { allowed: true; delayMs: number; succeed: () => void };

/**
 * Limite de tentativas de login em memória.
 *
 * - Chaves `ip` e `ip+usuário`: bloqueio total após `maxFailures` erros na janela.
 * - Chave `usuário` (qualquer IP): só atraso progressivo, para ninguém conseguir trancar o admin de propósito.
 *
 * Cada tentativa é contada como erro **antes** da verificação da senha (reserva), e devolvida se der certo.
 * Assim, logins em paralelo não furam o limite.
 */
export class LoginRateLimiter {
  private readonly entries = new Map<string, Entry>();

  constructor(
    private readonly options: RateLimitOptions = DEFAULT_RATE_LIMIT,
    private readonly now: () => number = Date.now,
  ) {}

  begin(ip: string, username: string): Attempt {
    const now = this.now();
    const lockKeys = [`ip:${ip}`, `ipuser:${ip}|${username}`];
    const userKey = `user:${username}`;

    const retryMs = Math.max(...lockKeys.map((k) => this.lockRemaining(k, now)));
    if (retryMs > 0) return { allowed: false, retryAfterSeconds: Math.ceil(retryMs / 1000) };

    const userFailures = this.current(userKey, now)?.failures ?? 0;
    const over = userFailures - this.options.userDelayAfter;
    const delayMs =
      over >= 0 ? Math.min(this.options.userDelayBaseMs * 2 ** over, this.options.userDelayMaxMs) : 0;

    const ipKey = lockKeys[0];
    const ipReservation = this.addFailure(ipKey, now, true);
    this.addFailure(lockKeys[1], now, true);
    this.addFailure(userKey, now, false);
    this.prune(now);
    let done = false;
    return {
      allowed: true,
      delayMs,
      succeed: () => {
        if (done) return;
        done = true;
        // Senha certa: zera o usuário e o par IP+usuário; no IP, só devolve esta tentativa.
        this.entries.delete(lockKeys[1]);
        this.entries.delete(userKey);
        const { entry, lockedNow } = ipReservation;
        if (lockedNow) {
          entry.lockedUntil = 0;
          entry.failures = this.options.maxFailures - 1;
        } else {
          entry.failures = Math.max(0, entry.failures - 1);
        }
      },
    };
  }

  get size(): number {
    return this.entries.size;
  }

  private current(key: string, now: number): Entry | undefined {
    const entry = this.entries.get(key);
    if (entry && entry.lockedUntil <= now && now - entry.firstAt > this.options.windowMs) {
      this.entries.delete(key);
      return undefined;
    }
    return entry;
  }

  private lockRemaining(key: string, now: number): number {
    const entry = this.current(key, now);
    return entry ? Math.max(0, entry.lockedUntil - now) : 0;
  }

  private addFailure(key: string, now: number, canLock: boolean): { entry: Entry; lockedNow: boolean } {
    let entry = this.current(key, now);
    if (!entry) {
      entry = { failures: 0, firstAt: now, lockedUntil: 0 };
    } else {
      this.entries.delete(key); // reinsere no fim: o Map vira uma fila por uso recente
    }
    this.entries.set(key, entry);
    entry.failures++;
    if (canLock && entry.failures >= this.options.maxFailures) {
      entry.lockedUntil = now + this.options.lockMs;
      entry.failures = 0;
      entry.firstAt = now;
      return { entry, lockedNow: true };
    }
    return { entry, lockedNow: false };
  }

  private prune(now: number): void {
    if (this.entries.size <= this.options.maxEntries) return;
    for (const key of [...this.entries.keys()]) this.current(key, now);
    // Ainda cheio: descarta os menos usados recentemente.
    const excess = this.entries.size - this.options.maxEntries;
    if (excess <= 0) return;
    let i = 0;
    for (const key of this.entries.keys()) {
      if (i++ >= excess) break;
      this.entries.delete(key);
    }
  }
}
