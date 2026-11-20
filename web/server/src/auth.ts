import argon2 from "argon2";
import { createHash, randomBytes, timingSafeEqual } from "node:crypto";
import type { Db } from "./db.js";

export interface User {
  id: number;
  username: string;
  isAdmin: boolean;
}

export interface Session {
  /** Identificador público da sessão (prefixo do hash do token): serve para listar/encerrar, nunca para autenticar. */
  id: string;
  user: User;
  csrfToken: string;
  expiresAt: number;
}

const TOKEN_BYTES = 32;
const HOUR_MS = 60 * 60 * 1000;
const MINUTE_MS = 60_000;
/** O "último uso" da sessão só é regravado depois deste intervalo (evita uma escrita por pedido). */
const TOUCH_INTERVAL_MS = MINUTE_MS;
export const DEFAULT_IDLE_MINUTES = 120;

export const MIN_PASSWORD_LENGTH = 12;
export const MAX_PASSWORD_LENGTH = 1024;

/** Regras de senha dos usuários do painel. Devolve a mensagem do problema, ou null se a senha serve. */
export function passwordProblem(password: string, username: string): string | null {
  if (password.length < MIN_PASSWORD_LENGTH) return `A senha precisa ter pelo menos ${MIN_PASSWORD_LENGTH} caracteres.`;
  if (password.length > MAX_PASSWORD_LENGTH) return "A senha é longa demais.";
  if (new Set(password).size < 4) return "A senha é simples demais: misture mais caracteres diferentes.";
  const lower = password.toLowerCase();
  const user = username.toLowerCase();
  if (lower === user || (user.length >= 4 && lower.includes(user))) return "A senha não pode conter o nome de usuário.";
  return null;
}

const publicId = (idHash: string) => idHash.slice(0, 16);

export interface SessionMeta {
  ip: string;
  userAgent: string;
}

export interface SessionListItem {
  id: string;
  createdAt: number;
  lastSeen: number;
  expiresAt: number;
  ip: string;
  userAgent: string;
}

export interface UserListItem {
  id: number;
  username: string;
  isAdmin: boolean;
  createdAt: number;
}

// Hash usado quando o usuário não existe, para o tempo de resposta não revelar quais usuários existem.
let dummyHash: Promise<string> | undefined;
function getDummyHash(): Promise<string> {
  dummyHash ??= argon2.hash(randomBytes(TOKEN_BYTES).toString("hex"));
  return dummyHash;
}

function hashToken(token: string): string {
  return createHash("sha256").update(token).digest("hex");
}

/** Comparação em tempo constante: compara os SHA-256 (tamanho fixo), então nem o tamanho do segredo vaza. */
export function safeEqual(a: string, b: string): boolean {
  const digest = (v: string) => createHash("sha256").update(v).digest();
  return timingSafeEqual(digest(a), digest(b));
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
    /** Tempo sem uso até a sessão cair (além do prazo absoluto de `sessionTtlHours`). */
    private readonly idleMinutes: number = DEFAULT_IDLE_MINUTES,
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

  createSession(user: User, meta: SessionMeta = { ip: "", userAgent: "" }): { token: string; session: Session } {
    const token = randomBytes(TOKEN_BYTES).toString("base64url");
    const csrfToken = randomBytes(TOKEN_BYTES).toString("base64url");
    const now = this.now();
    const expiresAt = now + this.sessionTtlHours * HOUR_MS;
    const idHash = hashToken(token);
    this.db.transaction(() => {
      this.db
        .prepare("INSERT INTO sessions (id_hash, user_id, csrf_token, created_at, expires_at) VALUES (?, ?, ?, ?, ?)")
        .run(idHash, user.id, csrfToken, now, expiresAt);
      this.db
        .prepare("INSERT INTO session_meta (id_hash, last_seen, ip, user_agent) VALUES (?, ?, ?, ?)")
        .run(idHash, now, meta.ip.slice(0, 64), meta.userAgent.slice(0, 200));
    })();
    return { token, session: { id: publicId(idHash), user, csrfToken, expiresAt } };
  }

  /**
   * Sessão válida pelo token do cookie. Cai por prazo absoluto (`expires_at`) ou por inatividade
   * (`idleMinutes` sem nenhum pedido autenticado).
   */
  getSession(token: string | undefined): Session | null {
    if (!token) return null;
    const idHash = hashToken(token);
    const row = this.db
      .prepare(
        `SELECT s.csrf_token, s.expires_at, s.created_at, m.last_seen, u.id, u.username, u.is_admin
           FROM sessions s JOIN users u ON u.id = s.user_id
           LEFT JOIN session_meta m ON m.id_hash = s.id_hash
          WHERE s.id_hash = ?`,
      )
      .get(idHash) as
      | {
          csrf_token: string;
          expires_at: number;
          created_at: number;
          last_seen: number | null;
          id: number;
          username: string;
          is_admin: number;
        }
      | undefined;
    if (!row) return null;
    const now = this.now();
    const lastSeen = row.last_seen ?? row.created_at;
    if (row.expires_at <= now || now - lastSeen > this.idleMinutes * MINUTE_MS) {
      this.deleteSession(token);
      return null;
    }
    if (now - lastSeen >= TOUCH_INTERVAL_MS) {
      this.db
        .prepare(
          `INSERT INTO session_meta (id_hash, last_seen, ip, user_agent) VALUES (?, ?, '', '')
           ON CONFLICT(id_hash) DO UPDATE SET last_seen = excluded.last_seen`,
        )
        .run(idHash, now);
    }
    return {
      id: publicId(idHash),
      user: { id: row.id, username: row.username, isAdmin: row.is_admin === 1 },
      csrfToken: row.csrf_token,
      expiresAt: row.expires_at,
    };
  }

  /** Troca o token da sessão (novo id e novo CSRF) preservando o usuário: usar em eventos de privilégio. */
  rotateSession(oldToken: string | undefined, user: User, meta?: SessionMeta): { token: string; session: Session } {
    if (oldToken) this.deleteSession(oldToken);
    return this.createSession(user, meta);
  }

  listSessions(userId: number): SessionListItem[] {
    const rows = this.db
      .prepare(
        `SELECT s.id_hash, s.created_at, s.expires_at, m.last_seen, m.ip, m.user_agent
           FROM sessions s LEFT JOIN session_meta m ON m.id_hash = s.id_hash
          WHERE s.user_id = ? AND s.expires_at > ? ORDER BY s.created_at DESC`,
      )
      .all(userId, this.now()) as {
      id_hash: string;
      created_at: number;
      expires_at: number;
      last_seen: number | null;
      ip: string | null;
      user_agent: string | null;
    }[];
    const idleLimit = this.now() - this.idleMinutes * MINUTE_MS;
    return rows
      .map((r) => ({
        id: publicId(r.id_hash),
        createdAt: r.created_at,
        lastSeen: r.last_seen ?? r.created_at,
        expiresAt: r.expires_at,
        ip: r.ip ?? "",
        userAgent: r.user_agent ?? "",
      }))
      .filter((r) => r.lastSeen >= idleLimit);
  }

  /** Encerra uma sessão do usuário pelo id público. Sessão de outro usuário não existe para ele. */
  revokeSession(userId: number, id: string): boolean {
    if (!/^[0-9a-f]{16}$/.test(id)) return false;
    return (
      this.db.prepare("DELETE FROM sessions WHERE user_id = ? AND substr(id_hash, 1, 16) = ?").run(userId, id).changes > 0
    );
  }

  /** Encerra todas as sessões do usuário, menos a do `keepToken` (se informado). */
  revokeAllSessions(userId: number, keepToken?: string): number {
    if (keepToken) {
      return this.db.prepare("DELETE FROM sessions WHERE user_id = ? AND id_hash <> ?").run(userId, hashToken(keepToken)).changes;
    }
    return this.db.prepare("DELETE FROM sessions WHERE user_id = ?").run(userId).changes;
  }

  /** Troca a senha; exige a senha atual. Não mexe nas sessões (quem chama decide). */
  async changePassword(userId: number, current: string, next: string): Promise<boolean> {
    const row = this.db.prepare("SELECT * FROM users WHERE id = ?").get(userId) as UserRow | undefined;
    if (!row) return false;
    const ok = await argon2.verify(row.password_hash, current).catch(() => false);
    if (!ok) return false;
    const hash = await argon2.hash(next, { type: argon2.argon2id });
    this.db.prepare("UPDATE users SET password_hash = ? WHERE id = ?").run(hash, userId);
    return true;
  }

  listUsers(): UserListItem[] {
    const rows = this.db.prepare("SELECT id, username, is_admin, created_at FROM users ORDER BY id").all() as {
      id: number;
      username: string;
      is_admin: number;
      created_at: number;
    }[];
    return rows.map((r) => ({ id: r.id, username: r.username, isAdmin: r.is_admin === 1, createdAt: r.created_at }));
  }

  findUser(username: string): User | undefined {
    const r = this.db.prepare("SELECT id, username, is_admin FROM users WHERE username = ?").get(username) as
      | { id: number; username: string; is_admin: number }
      | undefined;
    return r && { id: r.id, username: r.username, isAdmin: r.is_admin === 1 };
  }

  getUser(id: number): User | undefined {
    const r = this.db.prepare("SELECT id, username, is_admin FROM users WHERE id = ?").get(id) as
      | { id: number; username: string; is_admin: number }
      | undefined;
    return r && { id: r.id, username: r.username, isAdmin: r.is_admin === 1 };
  }

  /** Remove o usuário (contas de e-mail, chave de IA e sessões saem junto, por ON DELETE CASCADE). */
  deleteUser(id: number): boolean {
    return this.db.prepare("DELETE FROM users WHERE id = ?").run(id).changes > 0;
  }

  deleteSession(token: string): void {
    this.db.prepare("DELETE FROM sessions WHERE id_hash = ?").run(hashToken(token));
  }

  purgeExpiredSessions(): number {
    const now = this.now();
    return this.db
      .prepare(
        `DELETE FROM sessions WHERE expires_at <= ?1
            OR COALESCE((SELECT last_seen FROM session_meta m WHERE m.id_hash = sessions.id_hash), created_at) < ?2`,
      )
      .run(now, now - this.idleMinutes * MINUTE_MS).changes;
  }
}
