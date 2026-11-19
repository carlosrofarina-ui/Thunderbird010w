import { defineConfig } from "@playwright/test";

const PORT = 18080;

export default defineConfig({
  testDir: "e2e",
  timeout: 30_000,
  retries: 0,
  reporter: "list",
  use: {
    baseURL: `http://localhost:${PORT}`,
    trace: "off",
    viewport: { width: 1280, height: 800 },
    // Permite usar um Chromium já instalado (ex.: PW_CHROMIUM_PATH=/opt/pw-browsers/chromium).
    launchOptions: process.env.PW_CHROMIUM_PATH ? { executablePath: process.env.PW_CHROMIUM_PATH } : {},
  },
  webServer: {
    command: "rm -rf .e2e-data && node dist/server/main.js",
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
    },
  },
});
