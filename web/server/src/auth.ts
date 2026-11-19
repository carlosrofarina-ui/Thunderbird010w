import argon2 from "argon2";
import { createHash, randomBytes, timingSafeEqual } from "node:crypto";
import type { Db } from "./db.js";

export interface User {
  id: number;
  username: string;
  isAdmin: boolean;
}

export interface Session {
  user: User;
  csrfToken: string;
  expiresAt: number;
}

const TOKEN_BYTES = 32;
const HOUR_MS = 60 * 60 * 1000;

// Hash usado quando o usuário não existe, para o tempo de resposta não revelar quais usuários existem.
let dummyHash: Promise<string> | undefined;
function getDummyHash(): Promise<string> {
  dummyHash ??= argon2.hash(randomBytes(TOKEN_BYTES).toString("hex"));
  return dummyHash;
}

function hashToken(token: string): string {
  return createHash("sha256").update(token).digest("hex");
}

export function safeEqual(a: string, b: string): boolean {
  const bufA = Buffer.from(a);
  const bufB = Buffer.from(b);
  return bufA.length === bufB.length && timingSafeEqual(bufA, bufB);
}

interface UserRow {
  id: number;
  username: string;
  password_hash: string;
  is_admin: number;
}

export class AuthService {
  constructor(
    private readonly db: Db,
    private readonly sessionTtlHours: number,
    private readonly now: () => number = Date.now,
  ) {}

  countUsers(): number {
    return (this.db.prepare("SELECT COUNT(*) AS n FROM users").get() as { n: number }).n;
  }

  async createUser(username: string, password: string, isAdmin: boolean): Promise<User> {
    const hash = await argon2.hash(password, { type: argon2.argon2id });
    const info = this.db
      .prepare("INSERT INTO users (username, password_hash, is_admin, created_at) VALUES (?, ?, ?, ?)")
      .run(username, hash, isAdmin ? 1 : 0, this.now());
    return { id: Number(info.lastInsertRowid), username, isAdmin };
  }

  /** Cria o primeiro administrador a partir das variáveis de ambiente, só se o banco não tiver usuários. */
  async ensureInitialAdmin(username?: string, password?: string): Promise<"created" | "exists" | "missing"> {
    if (this.countUsers() > 0) return "exists";
    if (!username || !password) return "missing";
    await this.createUser(username, password, true);
    return "created";
  }

  async verifyCredentials(username: string, password: string): Promise<User | null> {
    const row = this.db.prepare("SELECT * FROM users WHERE username = ?").get(username) as UserRow | undefined;
    if (!row) {
      await argon2.verify(await getDummyHash(), password).catch(() => false);
      return null;
    }
    const ok = await argon2.verify(row.password_hash, password).catch(() => false);
    return ok ? { id: row.id, username: row.username, isAdmin: row.is_admin === 1 } : null;
  }

  createSession(user: User): { token: string; session: Session } {
    const token = randomBytes(TOKEN_BYTES).toString("base64url");
    const csrfToken = randomBytes(TOKEN_BYTES).toString("base64url");
    const now = this.now();
    const expiresAt = now + this.sessionTtlHours * HOUR_MS;
    this.db
      .prepare("INSERT INTO sessions (id_hash, user_id, csrf_token, created_at, expires_at) VALUES (?, ?, ?, ?, ?)")
      .run(hashToken(token), user.id, csrfToken, now, expiresAt);
    return { token, session: { user, csrfToken, expiresAt } };
  }

  getSession(token: string | undefined): Session | null {
    if (!token) return null;
    const row = this.db
      .prepare(
        `SELECT s.csrf_token, s.expires_at, u.id, u.username, u.is_admin
           FROM sessions s JOIN users u ON u.id = s.user_id
          WHERE s.id_hash = ?`,
      )
      .get(hashToken(token)) as
      | { csrf_token: string; expires_at: number; id: number; username: string; is_admin: number }
      | undefined;
    if (!row) return null;
    if (row.expires_at <= this.now()) {
      this.deleteSession(token);
      return null;
    }
    return {
      user: { id: row.id, username: row.username, isAdmin: row.is_admin === 1 },
      csrfToken: row.csrf_token,
      expiresAt: row.expires_at,
    };
  }

  deleteSession(token: string): void {
    this.db.prepare("DELETE FROM sessions WHERE id_hash = ?").run(hashToken(token));
  }

  purgeExpiredSessions(): number {
    return this.db.prepare("DELETE FROM sessions WHERE expires_at <= ?").run(this.now()).changes;
  }
}

export interface RateLimitOptions {
  maxFailures: number;
  windowMs: number;
  lockMs: number;
}

/**
 * Limite de tentativas de login em memória, por chave (IP e usuário são contados separadamente).
 * Depois de `maxFailures` erros dentro de `windowMs`, a chave fica bloqueada por `lockMs`.
 */
export class LoginRateLimiter {
  private readonly entries = new Map<string, { failures: number; firstAt: number; lockedUntil: number }>();

  constructor(
    private readonly options: RateLimitOptions,
    private readonly now: () => number = Date.now,
  ) {}

  /** Retorna os segundos restantes de bloqueio, ou 0 se a chave está liberada. */
  retryAfterSeconds(key: string): number {
    const entry = this.entries.get(key);
    if (!entry) return 0;
    const remaining = entry.lockedUntil - this.now();
    return remaining > 0 ? Math.ceil(remaining / 1000) : 0;
  }

  recordFailure(key: string): void {
    const now = this.now();
    let entry = this.entries.get(key);
    if (!entry || now - entry.firstAt > this.options.windowMs) {
      entry = { failures: 0, firstAt: now, lockedUntil: 0 };
      this.entries.set(key, entry);
    }
    entry.failures++;
    if (entry.failures >= this.options.maxFailures) {
      entry.lockedUntil = now + this.options.lockMs;
      entry.failures = 0;
      entry.firstAt = now;
    }
    this.prune(now);
  }

  reset(key: string): void {
    this.entries.delete(key);
  }

  private prune(now: number): void {
    const maxEntries = 10_000;
    if (this.entries.size <= maxEntries) return;
    for (const [key, entry] of this.entries) {
      if (entry.lockedUntil < now && now - entry.firstAt > this.options.windowMs) {
        this.entries.delete(key);
      }
    }
  }
}
