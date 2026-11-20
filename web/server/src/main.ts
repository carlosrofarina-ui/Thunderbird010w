import { buildApp } from "./app.js";
import { AuthService } from "./auth.js";
import { ConfigError, loadConfig } from "./config.js";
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
