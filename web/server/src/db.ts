import Database from "better-sqlite3";
import { mkdirSync } from "node:fs";
import { join } from "node:path";

export type Db = Database.Database;

/** Migrações em ordem. Nunca altere uma já publicada: acrescente outra no fim. */
const MIGRATIONS: string[] = [
  `CREATE TABLE users (
     id INTEGER PRIMARY KEY AUTOINCREMENT,
     username TEXT NOT NULL UNIQUE COLLATE NOCASE,
     password_hash TEXT NOT NULL,
     is_admin INTEGER NOT NULL DEFAULT 0,
     created_at INTEGER NOT NULL
   );
   CREATE TABLE sessions (
     id_hash TEXT PRIMARY KEY,
     user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
     csrf_token TEXT NOT NULL,
     created_at INTEGER NOT NULL,
     expires_at INTEGER NOT NULL
   );
   CREATE INDEX sessions_expires ON sessions(expires_at);`,
  // W3: contas de e-mail IMAP/SMTP. A senha fica cifrada (SecretBox, com o id da conta como AAD).
  `CREATE TABLE mail_accounts (
     id INTEGER PRIMARY KEY AUTOINCREMENT,
     user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
     label TEXT NOT NULL,
     email TEXT NOT NULL,
     imap_host TEXT NOT NULL,
     imap_port INTEGER NOT NULL,
     imap_security TEXT NOT NULL,
     smtp_host TEXT NOT NULL,
     smtp_port INTEGER NOT NULL,
     smtp_security TEXT NOT NULL,
     username TEXT NOT NULL,
     password_enc TEXT NOT NULL,
     created_at INTEGER NOT NULL,
     updated_at INTEGER NOT NULL
   );
   CREATE INDEX mail_accounts_user ON mail_accounts(user_id);`,
  // W6: IA (OpenRouter). Uma linha por usuário; a chave fica cifrada (SecretBox, AAD por usuário).
  `CREATE TABLE ai_settings (
     user_id INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
     api_key_enc TEXT NOT NULL,
     key_last4 TEXT NOT NULL,
     model TEXT NOT NULL,
     updated_at INTEGER NOT NULL
   );`,
  // W7: segurança. Tabelas novas (as existentes não mudam): lockout de login que sobrevive a reinício,
  // metadados das sessões (último uso, IP, navegador) e trilha de auditoria sem segredos.
  `CREATE TABLE login_limits (
     key TEXT PRIMARY KEY,
     failures INTEGER NOT NULL,
     first_at INTEGER NOT NULL,
     locked_until INTEGER NOT NULL
   );
   CREATE TABLE session_meta (
     id_hash TEXT PRIMARY KEY REFERENCES sessions(id_hash) ON DELETE CASCADE,
     last_seen INTEGER NOT NULL,
     ip TEXT NOT NULL,
     user_agent TEXT NOT NULL
   );
   CREATE TABLE audit_log (
     id INTEGER PRIMARY KEY AUTOINCREMENT,
     ts INTEGER NOT NULL,
     event TEXT NOT NULL,
     user_id INTEGER,
     username TEXT,
     ip TEXT,
     detail TEXT
   );
   CREATE INDEX audit_log_ts ON audit_log(ts);`,
  // W10: conta somente leitura (IMAP ok, SMTP indisponível). Tabela nova, sem mexer em mail_accounts:
  // contas existentes não têm linha aqui e continuam com envio habilitado.
  `CREATE TABLE mail_account_readonly (
     account_id INTEGER PRIMARY KEY REFERENCES mail_accounts(id) ON DELETE CASCADE
   );`,
];

export function openDatabase(dataDir: string | ":memory:"): Db {
  let db: Db;
  if (dataDir === ":memory:") {
    db = new Database(":memory:");
  } else {
    mkdirSync(dataDir, { recursive: true });
    db = new Database(join(dataDir, "mandai.db"));
    db.pragma("journal_mode = WAL");
  }
  db.pragma("foreign_keys = ON");
  migrate(db);
  return db;
}

export function migrate(db: Db): void {
  const current = db.pragma("user_version", { simple: true }) as number;
  for (let i = current; i < MIGRATIONS.length; i++) {
    db.transaction(() => {
      db.exec(MIGRATIONS[i]);
      db.pragma(`user_version = ${i + 1}`);
    })();
  }
}
