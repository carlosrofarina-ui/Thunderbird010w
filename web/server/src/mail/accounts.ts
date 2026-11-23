import type { SecretBox } from "../crypto.js";
import type { Db } from "../db.js";
import { isValidHostSyntax } from "./hosts.js";
import type { Security } from "./presets.js";

export interface ServerSettings {
  host: string;
  port: number;
  security: Security;
}

/** Conta como devolvida ao navegador: nunca contém a senha. */
export interface MailAccountPublic {
  id: number;
  label: string;
  email: string;
  imap: ServerSettings;
  smtp: ServerSettings;
  username: string;
  /** IMAP funciona, mas o envio (SMTP) não: listar e ler valem; escrever, responder e encaminhar não. */
  readOnly: boolean;
}

/** Conta com a senha decifrada, só para uso interno (conexão IMAP/SMTP). */
export interface MailAccountSecret extends MailAccountPublic {
  password: string;
}

export interface AccountInput {
  label: string;
  email: string;
  imap: ServerSettings;
  smtp: ServerSettings;
  username: string;
  /** Vazio na edição = manter a senha guardada. */
  password: string;
  /** Escolha explícita do usuário de guardar a conta sem envio. Ausente = envio habilitado. */
  readOnly?: boolean;
}

interface Row {
  id: number;
  user_id: number;
  label: string;
  email: string;
  imap_host: string;
  imap_port: number;
  imap_security: string;
  smtp_host: string;
  smtp_port: number;
  smtp_security: string;
  username: string;
  password_enc: string;
  read_only: number;
}

const SECURITY = new Set<Security>(["tls", "starttls", "none"]);
const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const LIMITS = { label: 100, email: 254, username: 256, password: 1024, host: 253 };

const SELECT = `SELECT a.*, (r.account_id IS NOT NULL) AS read_only
  FROM mail_accounts a LEFT JOIN mail_account_readonly r ON r.account_id = a.id`;

export const aad = (id: number) => `mail_account:${id}`;

export class AccountStore {
  constructor(
    private readonly db: Db,
    private readonly box: SecretBox,
    private readonly now: () => number = Date.now,
  ) {}

  list(userId: number): MailAccountPublic[] {
    const rows = this.db
      .prepare(`${SELECT} WHERE a.user_id = ? ORDER BY a.id`)
      .all(userId) as Row[];
    return rows.map(toPublic);
  }

  get(userId: number, id: number): MailAccountPublic | undefined {
    const row = this.row(userId, id);
    return row && toPublic(row);
  }

  /** Conta com a senha decifrada. Só para conectar; nunca devolva isso pela API. */
  getWithSecret(userId: number, id: number): MailAccountSecret | undefined {
    const row = this.row(userId, id);
    if (!row) return undefined;
    return { ...toPublic(row), password: this.box.decrypt(row.password_enc, aad(row.id)) };
  }

  create(userId: number, input: AccountInput): MailAccountPublic {
    const ts = this.now();
    const id = this.db.transaction(() => {
      const info = this.db
        .prepare(
          `INSERT INTO mail_accounts (user_id, label, email, imap_host, imap_port, imap_security,
             smtp_host, smtp_port, smtp_security, username, password_enc, created_at, updated_at)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, '', ?, ?)`,
        )
        .run(userId, ...settingsParams(input), ts, ts);
      const newId = Number(info.lastInsertRowid);
      // A senha é cifrada com o id da conta como AAD: um valor copiado para outra linha não decifra.
      this.db
        .prepare("UPDATE mail_accounts SET password_enc = ? WHERE id = ?")
        .run(this.box.encrypt(input.password, aad(newId)), newId);
      this.setReadOnly(newId, input.readOnly === true);
      return newId;
    })();
    return this.get(userId, id)!;
  }

  update(userId: number, id: number, input: AccountInput): MailAccountPublic | undefined {
    const updated = this.db.transaction(() => {
      if (!this.row(userId, id)) return false;
      this.db
        .prepare(
          `UPDATE mail_accounts SET label = ?, email = ?, imap_host = ?, imap_port = ?, imap_security = ?,
             smtp_host = ?, smtp_port = ?, smtp_security = ?, username = ?, updated_at = ?
           WHERE id = ? AND user_id = ?`,
        )
        .run(...settingsParams(input), this.now(), id, userId);
      if (input.password) {
        this.db
          .prepare("UPDATE mail_accounts SET password_enc = ? WHERE id = ? AND user_id = ?")
          .run(this.box.encrypt(input.password, aad(id)), id, userId);
      }
      this.setReadOnly(id, input.readOnly === true);
      return true;
    })();
    return updated ? this.get(userId, id) : undefined;
  }

  delete(userId: number, id: number): boolean {
    return this.db.prepare("DELETE FROM mail_accounts WHERE id = ? AND user_id = ?").run(id, userId).changes > 0;
  }

  private setReadOnly(id: number, readOnly: boolean): void {
    if (readOnly) this.db.prepare("INSERT OR IGNORE INTO mail_account_readonly (account_id) VALUES (?)").run(id);
    else this.db.prepare("DELETE FROM mail_account_readonly WHERE account_id = ?").run(id);
  }

  private row(userId: number, id: number): Row | undefined {
    return this.db.prepare(`${SELECT} WHERE a.id = ? AND a.user_id = ?`).get(id, userId) as
      | Row
      | undefined;
  }
}

function settingsParams(i: AccountInput) {
  return [
    i.label,
    i.email,
    i.imap.host,
    i.imap.port,
    i.imap.security,
    i.smtp.host,
    i.smtp.port,
    i.smtp.security,
    i.username,
  ] as const;
}

function toPublic(r: Row): MailAccountPublic {
  return {
    id: r.id,
    label: r.label,
    email: r.email,
    imap: { host: r.imap_host, port: r.imap_port, security: r.imap_security as Security },
    smtp: { host: r.smtp_host, port: r.smtp_port, security: r.smtp_security as Security },
    username: r.username,
    readOnly: r.read_only === 1,
  };
}

/**
 * A senha guardada só pode ser reaproveitada para o mesmo destino: mesmo usuário e mesmos servidores,
 * portas e segurança. Sem isso, quem tem a sessão poderia mandar a senha para um servidor que controla.
 */
export function sameConnectionTarget(stored: MailAccountPublic, input: AccountInput): boolean {
  const same = (a: ServerSettings, b: ServerSettings) => a.host === b.host && a.port === b.port && a.security === b.security;
  return stored.username === input.username && same(stored.imap, input.imap) && same(stored.smtp, input.smtp);
}

export type ValidationResult = { ok: true; value: AccountInput } | { ok: false; field: string };

/** Valida e normaliza o corpo vindo do navegador. `requirePassword` = criação. */
export function validateAccountInput(body: unknown, requirePassword: boolean): ValidationResult {
  const b = (typeof body === "object" && body !== null ? body : {}) as Record<string, unknown>;
  const str = (v: unknown) => (typeof v === "string" ? v.trim() : "");

  const email = str(b.email).toLowerCase();
  if (!EMAIL_RE.test(email) || email.length > LIMITS.email) return { ok: false, field: "email" };
  const label = str(b.label) || email;
  if (label.length > LIMITS.label) return { ok: false, field: "label" };
  const username = str(b.username) || email;
  if (username.length > LIMITS.username) return { ok: false, field: "username" };
  const password = typeof b.password === "string" ? b.password : "";
  if ((requirePassword && !password) || password.length > LIMITS.password) return { ok: false, field: "password" };

  const imap = validateServer(b.imap);
  if (!imap) return { ok: false, field: "imap" };
  const smtp = validateServer(b.smtp);
  if (!smtp) return { ok: false, field: "smtp" };

  return { ok: true, value: { label, email, username, password, imap, smtp, readOnly: b.readOnly === true } };
}

function validateServer(v: unknown): ServerSettings | undefined {
  if (typeof v !== "object" || v === null) return undefined;
  const s = v as Record<string, unknown>;
  const host = typeof s.host === "string" ? s.host.trim().toLowerCase() : "";
  const port = typeof s.port === "number" ? s.port : Number(s.port);
  const security = s.security as Security;
  if (!host || host.length > LIMITS.host || !isValidHostSyntax(host)) return undefined;
  if (!Number.isInteger(port) || port < 1 || port > 65535) return undefined;
  if (!SECURITY.has(security)) return undefined;
  return { host, port, security };
}
