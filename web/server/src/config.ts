import { isIP } from "node:net";
import { DEFAULT_KEY_ID, validKeyId } from "./crypto.js";

export interface Config {
  port: number;
  host: string;
  dataDir: string;
  secret: string;
  /** Id da chave mestra atual (MANDAI_SECRET_ID), gravado nos segredos cifrados; muda a cada rotação. */
  secretId: string;
  adminUser?: string;
  adminPassword?: string;
  cookieSecure: boolean;
  /** IPs/CIDRs dos proxies confiáveis (MANDAI_TRUSTED_PROXY, separados por vírgula). Vazio = nenhum. */
  trustedProxies: string[];
  clientDir: string;
  /** Prazo absoluto da sessão. */
  sessionTtlHours: number;
  /** Sessão sem uso por este tempo cai. */
  sessionIdleMinutes: number;
  /** Permite servidores de e-mail em rede privada/loopback (só testes com GreenMail). */
  allowPrivateMailHosts: boolean;
  /** Permite IMAP/SMTP sem criptografia, com senha em texto claro (só testes com GreenMail). */
  allowInsecureMail: boolean;
  /** Portas extras permitidas para IMAP/SMTP além das padrão (MANDAI_EXTRA_MAIL_PORTS). */
  extraMailPorts: number[];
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

  const port = intInRange("PORT", env.PORT, 8080, 1, 65535);
  const sessionTtlHours = intInRange("MANDAI_SESSION_TTL_HOURS", env.MANDAI_SESSION_TTL_HOURS, 12, 1, 24 * 30);

  const secretId = env.MANDAI_SECRET_ID?.trim() || DEFAULT_KEY_ID;
  if (!validKeyId(secretId)) {
    throw new ConfigError("MANDAI_SECRET_ID inválido: use até 32 letras, números, _ ou -.");
  }
  const sessionIdleMinutes = intInRange("MANDAI_SESSION_IDLE_MINUTES", env.MANDAI_SESSION_IDLE_MINUTES, 120, 5, 24 * 60);

  return {
    port,
    host: env.HOST ?? "0.0.0.0",
    dataDir: env.MANDAI_DATA_DIR ?? "./data",
    secret,
    secretId,
    adminUser: env.MANDAI_ADMIN_USER?.trim() || undefined,
    adminPassword,
    cookieSecure: env.MANDAI_COOKIE_SECURE !== "false",
    trustedProxies: parseProxyList(env.MANDAI_TRUSTED_PROXY),
    clientDir: env.MANDAI_CLIENT_DIR ?? new URL("../client", import.meta.url).pathname,
    sessionTtlHours,
    sessionIdleMinutes,
    allowPrivateMailHosts: env.MANDAI_ALLOW_PRIVATE_MAIL_HOSTS === "true",
    allowInsecureMail: env.MANDAI_ALLOW_INSECURE_MAIL === "true",
    extraMailPorts: parsePortList(env.MANDAI_EXTRA_MAIL_PORTS),
  };
}

function intInRange(name: string, raw: string | undefined, fallback: number, min: number, max: number): number {
  if (raw === undefined || raw.trim() === "") return fallback;
  const value = Number(raw);
  if (!Number.isInteger(value) || value < min || value > max) {
    throw new ConfigError(`${name} inválido: use um número inteiro entre ${min} e ${max}.`);
  }
  return value;
}

function parsePortList(raw: string | undefined): number[] {
  const items = (raw ?? "")
    .split(",")
    .map((s) => s.trim())
    .filter((s) => s.length > 0);
  return items.map((item) => {
    const port = Number(item);
    if (!/^\d+$/.test(item) || port < 1 || port > 65535) {
      throw new ConfigError(`MANDAI_EXTRA_MAIL_PORTS inválido: "${item}" (use portas separadas por vírgula).`);
    }
    return port;
  });
}

function parseProxyList(raw: string | undefined): string[] {
  const items = (raw ?? "")
    .split(",")
    .map((s) => s.trim())
    .filter((s) => s.length > 0);
  for (const item of items) {
    const [addr, bits, extra] = item.split("/");
    const version = isIP(addr);
    const maxBits = version === 4 ? 32 : 128;
    const bitsOk = bits === undefined || (/^\d+$/.test(bits) && Number(bits) <= maxBits);
    if (version === 0 || !bitsOk || extra !== undefined) {
      throw new ConfigError(`MANDAI_TRUSTED_PROXY inválido: "${item}" (use IPs ou CIDRs separados por vírgula).`);
    }
  }
  return items;
}
