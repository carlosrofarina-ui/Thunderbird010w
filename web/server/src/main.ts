import { buildApp } from "./app.js";
import { AuthService } from "./auth.js";
import { ConfigError, loadConfig } from "./config.js";
import { foreignKeyIds } from "./crypto.js";
import { openDatabase } from "./db.js";

async function main(): Promise<void> {
  let config;
  try {
    config = loadConfig();
  } catch (e) {
    if (e instanceof ConfigError) {
      console.error(`Erro de configuração: ${e.message}`);
      process.exit(1);
    }
    throw e;
  }

  const db = openDatabase(config.dataDir);
  const encrypted = [
    ...(db.prepare("SELECT password_enc AS v FROM mail_accounts").all() as { v: string }[]),
    ...(db.prepare("SELECT api_key_enc AS v FROM ai_settings").all() as { v: string }[]),
  ].map((r) => r.v);
  const foreign = foreignKeyIds(encrypted, config.secretId);
  if (foreign.length > 0) {
    console.error(
      `Erro de configuração: o banco tem segredos cifrados com a chave "${foreign.join('", "')}", mas MANDAI_SECRET_ID ` +
        `é "${config.secretId}". Use o MANDAI_SECRET e o MANDAI_SECRET_ID corretos no .env ou conclua a rotação ` +
        "(veja web/SECURITY.md).",
    );
    process.exit(1);
  }
  const auth = new AuthService(db, config.sessionTtlHours, Date.now, config.sessionIdleMinutes);
  const admin = await auth.ensureInitialAdmin(config.adminUser, config.adminPassword);
  if (admin === "created") console.log(`Administrador "${config.adminUser}" criado.`);
  if (admin === "missing") {
    console.error("Nenhum usuário cadastrado: defina MANDAI_ADMIN_USER e MANDAI_ADMIN_PASSWORD no primeiro início.");
    process.exit(1);
  }

  const app = await buildApp({ config, db, auth, logger: true });
  const shutdown = async (): Promise<void> => {
    await app.close();
    db.close();
    process.exit(0);
  };
  process.on("SIGTERM", () => void shutdown());
  process.on("SIGINT", () => void shutdown());

  await app.listen({ port: config.port, host: config.host });
}

void main();
