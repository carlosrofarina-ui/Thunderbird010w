import type { Db } from "./db.js";

/** Eventos de segurança registrados. Nunca guardam senhas, chaves, tokens ou conteúdo de e-mail. */
export type AuditEvent =
  | "login_ok"
  | "login_fail"
  | "lockout"
  | "logout"
  | "logout_all"
  | "session_revoked"
  | "password_change"
  | "user_add"
  | "user_remove"
  | "mail_account_add"
  | "mail_account_remove"
  | "ai_key_set"
  | "ai_key_removed"
  | "mail_send";

export interface AuditEntry {
  id: number;
  ts: number;
  event: AuditEvent;
  userId: number | null;
  username: string | null;
  ip: string | null;
  detail: string | null;
}

export interface AuditInput {
  userId?: number | null;
  username?: string | null;
  ip?: string | null;
  /** Texto curto e sem segredos (ex.: "conta 3"). */
  detail?: string | null;
}

export const AUDIT_RETENTION_MS = 90 * 24 * 60 * 60 * 1000;
export const MAX_AUDIT_PAGE = 200;

const clip = (v: string | null | undefined, max: number): string | null =>
  v === null || v === undefined ? null : v.replace(/[\r\n\0]/g, " ").slice(0, max);

export type SecurityLogger = (event: AuditEvent, fields: { userId: number | null; ip: string | null }) => void;

/** Trilha de auditoria no SQLite (retenção de 90 dias) + uma linha de log estruturado por evento. */
export class AuditLog {
  constructor(
    private readonly db: Db,
    private readonly now: () => number = Date.now,
    private readonly log?: SecurityLogger,
  ) {}

  record(event: AuditEvent, input: AuditInput = {}): void {
    const userId = input.userId ?? null;
    const ip = clip(input.ip, 64);
    this.db
      .prepare("INSERT INTO audit_log (ts, event, user_id, username, ip, detail) VALUES (?, ?, ?, ?, ?, ?)")
      .run(this.now(), event, userId, clip(input.username, 64), ip, clip(input.detail, 200));
    // O log vai para o stdout do contêiner: só evento, id do usuário e IP (nada de nomes, e-mails ou segredos).
    this.log?.(event, { userId, ip });
  }

  list(limit = 100, before?: number): AuditEntry[] {
    const size = Math.min(Math.max(1, Math.floor(limit)), MAX_AUDIT_PAGE);
    const rows = this.db
      .prepare(
        `SELECT id, ts, event, user_id, username, ip, detail FROM audit_log
          WHERE (? IS NULL OR id < ?) ORDER BY id DESC LIMIT ?`,
      )
      .all(before ?? null, before ?? null, size) as {
      id: number;
      ts: number;
      event: AuditEvent;
      user_id: number | null;
      username: string | null;
      ip: string | null;
      detail: string | null;
    }[];
    return rows.map((r) => ({
      id: r.id,
      ts: r.ts,
      event: r.event,
      userId: r.user_id,
      username: r.username,
      ip: r.ip,
      detail: r.detail,
    }));
  }

  purgeOld(): number {
    return this.db.prepare("DELETE FROM audit_log WHERE ts < ?").run(this.now() - AUDIT_RETENTION_MS).changes;
  }
}
