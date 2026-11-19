export interface Config {
  port: number;
  host: string;
  dataDir: string;
  secret: string;
  adminUser?: string;
  adminPassword?: string;
  cookieSecure: boolean;
  trustProxy: boolean;
  clientDir: string;
  sessionTtlHours: number;
}

const MIN_SECRET_LENGTH = 32;
const MIN_ADMIN_PASSWORD_LENGTH = 12;

export class ConfigError extends Error {}

export function loadConfig(env: NodeJS.ProcessEnv = process.env): Config {
  const secret = env.MANDAI_SECRET ?? "";
  if (secret.length < MIN_SECRET_LENGTH) {
    throw new ConfigError(
      `MANDAI_SECRET é obrigatório e precisa ter pelo menos ${MIN_SECRET_LENGTH} caracteres ` +
        "(gere com: openssl rand -base64 48).",
    );
  }

  const adminPassword = env.MANDAI_ADMIN_PASSWORD || undefined;
  if (adminPassword !== undefined && adminPassword.length < MIN_ADMIN_PASSWORD_LENGTH) {
    throw new ConfigError(`MANDAI_ADMIN_PASSWORD precisa ter pelo menos ${MIN_ADMIN_PASSWORD_LENGTH} caracteres.`);
  }

  return {
    port: Number(env.PORT ?? 8080),
    host: env.HOST ?? "0.0.0.0",
    dataDir: env.MANDAI_DATA_DIR ?? "./data",
    secret,
    adminUser: env.MANDAI_ADMIN_USER || undefined,
    adminPassword,
    cookieSecure: env.MANDAI_COOKIE_SECURE !== "false",
    trustProxy: env.MANDAI_TRUST_PROXY === "true",
    clientDir: env.MANDAI_CLIENT_DIR ?? new URL("../client", import.meta.url).pathname,
    sessionTtlHours: Number(env.MANDAI_SESSION_TTL_HOURS ?? 12),
  };
}
