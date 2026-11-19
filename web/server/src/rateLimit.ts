import { isIPv4, isIPv6 } from "node:net";

export interface RateLimitOptions {
  /** Erros dentro da janela que bloqueiam IP e IP+usuário. */
  maxFailures: number;
  windowMs: number;
  lockMs: number;
  /** A partir de quantos erros o usuário (em qualquer IP) passa a ter atraso progressivo e uma tentativa por vez. */
  userDelayAfter: number;
  userDelayBaseMs: number;
  userDelayMaxMs: number;
  /** Máximo de chaves guardadas em memória. */
  maxEntries: number;
  /** Máximo de logins sendo verificados ao mesmo tempo (Argon2 é caro). */
  maxConcurrent: number;
}

export const DEFAULT_RATE_LIMIT: RateLimitOptions = {
  maxFailures: 5,
  windowMs: 15 * 60_000,
  lockMs: 15 * 60_000,
  userDelayAfter: 5,
  userDelayBaseMs: 1_000,
  userDelayMaxMs: 30_000,
  maxEntries: 10_000,
  maxConcurrent: 8,
};

interface Entry {
  failures: number;
  /** Início da janela; na chave de usuário é renovado a cada erro (janela deslizante). */
  firstAt: number;
  lockedUntil: number;
}

export interface AllowedAttempt {
  allowed: true;
  delayMs: number;
  /** Senha certa: devolve a reserva. */
  succeed: () => void;
  /** Sempre chamar ao terminar (certo ou errado), para liberar as vagas de concorrência. */
  end: () => void;
}

export type Attempt = { allowed: false; retryAfterSeconds: number } | AllowedAttempt;

const KEYS_PER_ATTEMPT = 3;

/** IPv4 e IPv4 mapeado viram o próprio IPv4; IPv6 vira o prefixo /64 (um cliente costuma ter o /64 inteiro). */
export function ipKey(ip: string): string {
  const mapped = /^::ffff:(\d+\.\d+\.\d+\.\d+)$/i.exec(ip);
  if (mapped && isIPv4(mapped[1])) return mapped[1];
  if (!isIPv6(ip)) return ip;
  const [head, tail] = ip.toLowerCase().split("::");
  const headParts = head ? head.split(":") : [];
  const tailParts = tail !== undefined && tail !== "" ? tail.split(":") : [];
  const missing = tail === undefined ? 0 : 8 - headParts.length - tailParts.length;
  const groups = [...headParts, ...Array<string>(missing).fill("0"), ...tailParts];
  return `${groups
    .slice(0, 4)
    .map((g) => g.padStart(4, "0"))
    .join(":")}::/64`;
}

/**
 * Limite de tentativas de login em memória.
 *
 * - Chaves `ip` e `ip+usuário`: bloqueio total após `maxFailures` erros na janela.
 * - Chave `usuário` (qualquer IP): sem bloqueio total, para ninguém conseguir trancar o admin de propósito; depois de
 *   `userDelayAfter` erros, atraso progressivo e no máximo uma tentativa em andamento por vez.
 * - Teto global de verificações simultâneas.
 *
 * Cada tentativa é contada como erro **antes** da verificação da senha (reserva) e devolvida se der certo, então logins
 * em paralelo não furam o limite.
 */
export class LoginRateLimiter {
  private readonly entries = new Map<string, Entry>();
  private readonly userInFlight = new Set<string>();
  private inFlight = 0;

  constructor(
    private readonly options: RateLimitOptions = DEFAULT_RATE_LIMIT,
    private readonly now: () => number = Date.now,
  ) {}

  begin(ip: string, username: string): Attempt {
    const now = this.now();
    const ipK = `ip:${ipKey(ip)}`;
    const ipUserK = `ipuser:${ipKey(ip)}|${username}`;
    const userK = `user:${username}`;

    const retryMs = Math.max(this.lockRemaining(ipK, now), this.lockRemaining(ipUserK, now));
    if (retryMs > 0) return { allowed: false, retryAfterSeconds: Math.ceil(retryMs / 1000) };

    if (this.inFlight >= this.options.maxConcurrent) return { allowed: false, retryAfterSeconds: 1 };

    const userFailures = this.current(userK, now)?.failures ?? 0;
    const over = userFailures - this.options.userDelayAfter;
    const throttled = over >= 0;
    const delayMs = throttled ? Math.min(this.options.userDelayBaseMs * 2 ** over, this.options.userDelayMaxMs) : 0;
    if (throttled && this.userInFlight.has(userK)) {
      return { allowed: false, retryAfterSeconds: Math.max(1, Math.ceil(delayMs / 1000)) };
    }

    if (!this.makeRoom(now)) return { allowed: false, retryAfterSeconds: Math.ceil(this.options.lockMs / 1000) };

    const ipReservation = this.addFailure(ipK, now, true, false);
    this.addFailure(ipUserK, now, true, false);
    this.addFailure(userK, now, false, true);

    this.inFlight++;
    if (throttled) this.userInFlight.add(userK);

    let succeeded = false;
    let ended = false;
    return {
      allowed: true,
      delayMs,
      succeed: () => {
        if (succeeded) return;
        succeeded = true;
        // Senha certa: zera o usuário e o par IP+usuário; no IP, só devolve esta tentativa.
        this.entries.delete(ipUserK);
        this.entries.delete(userK);
        const { entry, lockedNow } = ipReservation;
        if (lockedNow) {
          entry.lockedUntil = 0;
          entry.failures = this.options.maxFailures - 1;
        } else {
          entry.failures = Math.max(0, entry.failures - 1);
        }
      },
      end: () => {
        if (ended) return;
        ended = true;
        this.inFlight--;
        if (throttled) this.userInFlight.delete(userK);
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

  private addFailure(
    key: string,
    now: number,
    canLock: boolean,
    sliding: boolean,
  ): { entry: Entry; lockedNow: boolean } {
    let entry = this.current(key, now);
    if (!entry) {
      entry = { failures: 0, firstAt: now, lockedUntil: 0 };
    } else {
      this.entries.delete(key); // reinsere no fim: o Map vira uma fila por uso recente
    }
    this.entries.set(key, entry);
    entry.failures++;
    if (sliding) entry.firstAt = now;
    if (canLock && entry.failures >= this.options.maxFailures) {
      entry.lockedUntil = now + this.options.lockMs;
      entry.failures = 0;
      entry.firstAt = now;
      return { entry, lockedNow: true };
    }
    return { entry, lockedNow: false };
  }

  /**
   * Garante espaço para as chaves de uma tentativa. Descarta expiradas e depois as menos usadas, mas nunca uma chave
   * bloqueada. Se o mapa estiver cheio só de bloqueios, retorna false (a tentativa é recusada).
   */
  private makeRoom(now: number): boolean {
    const limit = this.options.maxEntries - KEYS_PER_ATTEMPT;
    if (this.entries.size <= limit) return true;
    for (const key of [...this.entries.keys()]) this.current(key, now);
    for (const [key, entry] of this.entries) {
      if (this.entries.size <= limit) break;
      if (entry.lockedUntil <= now) this.entries.delete(key);
    }
    return this.entries.size <= limit;
  }
}
