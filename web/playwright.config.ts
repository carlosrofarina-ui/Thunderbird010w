import { defineConfig } from "@playwright/test";

const PORT = 18080;

export default defineConfig({
  testDir: "e2e",
  timeout: 30_000,
  retries: 0,
  // Um servidor e um banco compartilhados: os arquivos rodam em ordem (login.spec antes de mail.spec).
  workers: 1,
  reporter: "list",
  use: {
    baseURL: `http://localhost:${PORT}`,
    trace: "off",
    viewport: { width: 1280, height: 800 },
    // Permite usar um Chromium já instalado (ex.: PW_CHROMIUM_PATH=/opt/pw-browsers/chromium).
    launchOptions: process.env.PW_CHROMIUM_PATH ? { executablePath: process.env.PW_CHROMIUM_PATH } : {},
  },
  webServer: {
    // tsx: o servidor de teste (e2e/server.ts) é o de produção com uma OpenRouter falsa injetada.
    command: "rm -rf .e2e-data && npx tsx e2e/server.ts",
    url: `http://localhost:${PORT}/api/health`,
    reuseExistingServer: false,
    timeout: 30_000,
    env: {
      PORT: String(PORT),
      HOST: "127.0.0.1",
      MANDAI_SECRET: "e2e-secret-e2e-secret-e2e-secret-e2e",
      MANDAI_ADMIN_USER: "admin",
      MANDAI_ADMIN_PASSWORD: "senha-e2e-1234",
      MANDAI_DATA_DIR: ".e2e-data",
      MANDAI_CLIENT_DIR: "dist/client",
      // Só no teste: o GreenMail roda em 127.0.0.1, sem TLS e em portas não padrão.
      MANDAI_ALLOW_PRIVATE_MAIL_HOSTS: "true",
      MANDAI_ALLOW_INSECURE_MAIL: "true",
      // 13143/13025: IMAP falso e SMTP mudo do w10-somente-leitura.spec.ts.
      MANDAI_EXTRA_MAIL_PORTS: `${process.env.GREENMAIL_IMAP_PORT ?? "3143"},${process.env.GREENMAIL_SMTP_PORT ?? "3025"},13143,13025`,
    },
  },
});
