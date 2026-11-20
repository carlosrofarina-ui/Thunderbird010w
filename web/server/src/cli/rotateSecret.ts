import { pathToFileURL } from "node:url";
import { SecretBox, validKeyId } from "../crypto.js";
import { openDatabase, type Db } from "../db.js";
import { aad as aiAad } from "../ai/store.js";
import { aad as mailAad } from "../mail/accounts.js";

export interface RotationResult {
  mailAccounts: number;
  aiKeys: number;
}

/**
 * Recifra todos os segredos do banco (senhas de e-mail e chaves de IA) da chave antiga para a nova.
 * Tudo numa transação: se qualquer item não decifrar com a chave antiga, nada muda.
 * Com `dryRun`, só confere que tudo decifra e desfaz.
 */
export function rotateSecrets(db: Db, oldBox: SecretBox, newBox: SecretBox, dryRun = false): RotationResult {
  const result: RotationResult = { mailAccounts: 0, aiKeys: 0 };
  class DryRun extends Error {}
  try {
    // EXCLUSIVE + busy_timeout 0: se o servidor (ou outro processo) estiver usando o banco, aborta na hora.
    db.pragma("busy_timeout = 0");
    db.transaction(() => {
      const mail = db.prepare("SELECT id, password_enc FROM mail_accounts").all() as { id: number; password_enc: string }[];
      const updMail = db.prepare("UPDATE mail_accounts SET password_enc = ? WHERE id = ?");
      for (const row of mail) {
        const plain = oldBox.decrypt(row.password_enc, mailAad(row.id));
        const enc = newBox.encrypt(plain, mailAad(row.id));
        if (newBox.decrypt(enc, mailAad(row.id)) !== plain) throw new Error("verificação falhou (conta de e-mail)");
        updMail.run(enc, row.id);
        result.mailAccounts++;
      }
      const ai = db.prepare("SELECT user_id, api_key_enc FROM ai_settings").all() as { user_id: number; api_key_enc: string }[];
      const updAi = db.prepare("UPDATE ai_settings SET api_key_enc = ? WHERE user_id = ?");
      for (const row of ai) {
        const plain = oldBox.decrypt(row.api_key_enc, aiAad(row.user_id));
        const enc = newBox.encrypt(plain, aiAad(row.user_id));
        if (newBox.decrypt(enc, aiAad(row.user_id)) !== plain) throw new Error("verificação falhou (chave de IA)");
        updAi.run(enc, row.user_id);
        result.aiKeys++;
      }
      if (dryRun) throw new DryRun();
    }).exclusive();
  } catch (err) {
    if (!(err instanceof DryRun)) throw err;
  }
  return result;
}

const USAGE = `Rotação da chave mestra (MANDAI_SECRET).

Antes: pare o servidor e faça cópia do volume de dados. Variáveis:
  MANDAI_SECRET_OLD      chave atual (a que está hoje em MANDAI_SECRET)
  MANDAI_SECRET_OLD_ID   id da chave atual (padrão: k1)
  MANDAI_SECRET_NEW      chave nova (mínimo 32 caracteres; gere com: openssl rand -base64 48)
  MANDAI_SECRET_NEW_ID   id da chave nova (obrigatório e diferente do atual, ex.: k2)
  MANDAI_DATA_DIR        pasta do banco (padrão: ./data)
Opção: --dry-run  só confere que tudo decifra, sem gravar.
Depois: troque MANDAI_SECRET e MANDAI_SECRET_ID no .env pelos valores novos e suba o servidor.`;

function main(): void {
  const env = process.env;
  const dryRun = process.argv.includes("--dry-run");
  const fail = (msg: string): never => {
    console.error(`Erro: ${msg}\n\n${USAGE}`);
    process.exit(1);
  };
  const oldSecret = env.MANDAI_SECRET_OLD ?? "";
  const newSecret = env.MANDAI_SECRET_NEW ?? "";
  const oldId = env.MANDAI_SECRET_OLD_ID?.trim() || "k1";
  const newId = env.MANDAI_SECRET_NEW_ID?.trim() ?? "";
  if (oldSecret.length < 32 || newSecret.length < 32) fail("MANDAI_SECRET_OLD e MANDAI_SECRET_NEW precisam ter 32+ caracteres.");
  if (oldSecret === newSecret) fail("a chave nova é igual à antiga.");
  if (!validKeyId(oldId) || !validKeyId(newId)) fail("ids de chave inválidos (até 32 letras, números, _ ou -).");
  if (oldId === newId) fail("MANDAI_SECRET_NEW_ID precisa ser diferente de MANDAI_SECRET_OLD_ID.");

  const db = openDatabase(env.MANDAI_DATA_DIR ?? "./data");
  try {
    const r = rotateSecrets(db, new SecretBox(oldSecret, oldId), new SecretBox(newSecret, newId), dryRun);
    const prefix = dryRun ? "Simulação concluída (nada foi gravado)" : "Rotação concluída";
    console.log(`${prefix}: ${r.mailAccounts} senha(s) de e-mail e ${r.aiKeys} chave(s) de IA.`);
    if (!dryRun) console.log(`Agora use MANDAI_SECRET=<chave nova> e MANDAI_SECRET_ID=${newId} no .env.`);
  } catch (err) {
    // Sem detalhes do dado: só o motivo geral.
    const busy = err instanceof Error && /SQLITE_BUSY|locked/i.test(`${(err as { code?: string }).code} ${err.message}`);
    console.error(
      busy
        ? "Falhou e nada foi alterado: o banco está em uso. Pare o servidor (docker compose stop mandai) e tente de novo."
        : `Falhou e nada foi alterado: ${err instanceof Error ? err.message : "erro desconhecido"}`,
    );
    process.exitCode = 1;
  } finally {
    db.close();
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) main();
