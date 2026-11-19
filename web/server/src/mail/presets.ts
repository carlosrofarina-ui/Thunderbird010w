export type Security = "tls" | "starttls" | "none";

export interface MailPreset {
  id: string;
  name: string;
  /** Domínios de e-mail que usam este provedor (para sugerir pelo endereço). */
  domains: string[];
  imap: { host: string; port: number; security: Security };
  smtp: { host: string; port: number; security: Security };
  /** Orientação mostrada ao usuário (ex.: usar senha de app). */
  hint: string;
}

export const PRESETS: MailPreset[] = [
  {
    id: "gmail",
    name: "Gmail",
    domains: ["gmail.com", "googlemail.com"],
    imap: { host: "imap.gmail.com", port: 993, security: "tls" },
    smtp: { host: "smtp.gmail.com", port: 465, security: "tls" },
    hint:
      "Use uma senha de app: Conta Google → Segurança → Verificação em duas etapas → Senhas de app. " +
      "A senha normal da conta não funciona.",
  },
  {
    id: "outlook",
    name: "Outlook / Hotmail",
    domains: ["outlook.com", "hotmail.com", "live.com", "msn.com", "outlook.com.br", "hotmail.com.br"],
    imap: { host: "outlook.office365.com", port: 993, security: "tls" },
    smtp: { host: "smtp-mail.outlook.com", port: 587, security: "starttls" },
    hint:
      "A Microsoft está desligando o login por senha em contas pessoais; se falhar, use uma senha de app " +
      "(Conta Microsoft → Segurança → Opções de segurança avançadas). O login com a Microsoft virá depois.",
  },
  {
    id: "yahoo",
    name: "Yahoo",
    domains: ["yahoo.com", "yahoo.com.br", "ymail.com"],
    imap: { host: "imap.mail.yahoo.com", port: 993, security: "tls" },
    smtp: { host: "smtp.mail.yahoo.com", port: 465, security: "tls" },
    hint: "Use uma senha de app: Conta Yahoo → Segurança da conta → Gerar senha de app.",
  },
  {
    id: "uol",
    name: "UOL / BOL",
    domains: ["uol.com.br", "bol.com.br"],
    imap: { host: "imap.uol.com.br", port: 993, security: "tls" },
    smtp: { host: "smtps.uol.com.br", port: 587, security: "starttls" },
    hint: "Use o e-mail completo como usuário. Se tiver verificação em duas etapas, gere uma senha de app no UOL.",
  },
  {
    id: "terra",
    name: "Terra",
    domains: ["terra.com.br"],
    imap: { host: "imap.terra.com.br", port: 993, security: "tls" },
    smtp: { host: "smtp.terra.com.br", port: 587, security: "starttls" },
    hint: "Use o e-mail completo como usuário e a senha do Terra Mail.",
  },
];
