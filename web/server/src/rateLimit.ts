import { isIPv4, isIPv6 } from "node:net";
import type { Db } from "./db.js";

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
  /** Esta tentativa levou o IP ou o par IP+usuário ao bloqueio (vale se ela errar; se acertar o bloqueio é desfeito). */
  locked: boolean;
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
  /** Chaves mudadas desde o último `flush` (gravadas/removidas no SQLite). */
  private readonly dirty = new Set<string>();

  /**
   * Com `db`, o estado (erros e bloqueios por IP, IP+usuário e usuário) é gravado na tabela `login_limits` e
   * recarregado ao iniciar: reiniciar o servidor não zera bloqueios nem o atraso progressivo.
   */
  constructor(
    private readonly options: RateLimitOptions = DEFAULT_RATE_LIMIT,
    private readonly now: () => number = Date.now,
    private readonly db?: Db,
  ) {
    if (db) this.load(db);
  }

  private load(db: Db): void {
    const now = this.now();
    const rows = db
      .prepare("SELECT key, failures, first_at, locked_until FROM login_limits ORDER BY first_at")
      .all() as { key: string; failures: number; first_at: number; locked_until: number }[];
    for (const r of rows) {
      const entry: Entry = { failures: r.failures, firstAt: r.first_at, lockedUntil: r.locked_until };
      if (entry.lockedUntil <= now && now - entry.firstAt > this.options.windowMs) {
        this.dirty.add(r.key); // expirada: some do banco também
        continue;
      }
      this.entries.set(r.key, entry);
    }
    this.flush();
  }

  /** Grava no banco as chaves mudadas (síncrono; o SQLite local é rápido e isto roda uma vez por tentativa). */
  private flush(): void {
    if (!this.db || this.dirty.size === 0) return;
    const upsert = this.db.prepare(
      `INSERT INTO login_limits (key, failures, first_at, locked_until) VALUES (?, ?, ?, ?)
       ON CONFLICT(key) DO UPDATE SET failures = excluded.failures, first_at = excluded.first_at,
         locked_until = excluded.locked_until`,
    );
    const del = this.db.prepare("DELETE FROM login_limits WHERE key = ?");
    this.db.transaction(() => {
      for (const key of this.dirty) {
        const entry = this.entries.get(key);
        if (entry) upsert.run(key, entry.failures, entry.firstAt, entry.lockedUntil);
        else del.run(key);
      }
    })();
    this.dirty.clear();
  }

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
    const ipUserReservation = this.addFailure(ipUserK, now, true, false);
    this.addFailure(userK, now, false, true);

    this.flush();
    this.inFlight++;
    if (throttled) this.userInFlight.add(userK);

    let succeeded = false;
    let ended = false;
    return {
      allowed: true,
      delayMs,
      locked: ipReservation.lockedNow || ipUserReservation.lockedNow,
      succeed: () => {
        if (succeeded) return;
        succeeded = true;
        // Senha certa: zera o usuário e o par IP+usuário; no IP, só devolve esta tentativa.
        this.entries.delete(ipUserK);
        this.entries.delete(userK);
        this.dirty.add(ipUserK).add(userK).add(ipK);
        const { entry, lockedNow } = ipReservation;
        if (lockedNow) {
          entry.lockedUntil = 0;
          entry.failures = this.options.maxFailures - 1;
        } else {
          entry.failures = Math.max(0, entry.failures - 1);
        }
        this.flush();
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
      this.dirty.add(key);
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
    this.dirty.add(key);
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
      if (entry.lockedUntil <= now) {
        this.entries.delete(key);
        this.dirty.add(key);
      }
    }
    this.flush();
    return this.entries.size <= limit;
  }
}
