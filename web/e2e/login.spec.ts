import { expect, test } from "@playwright/test";

test("login, tela inicial e sair (com prints)", async ({ page }) => {
  await page.goto("/");
  await expect(page.getByRole("button", { name: "Entrar" })).toBeVisible();
  await page.screenshot({ path: "screenshots/01-login.png", fullPage: true });

  await page.getByLabel("Usuário").fill("admin");
  await page.getByLabel("Senha").fill("senha-errada");
  await page.getByRole("button", { name: "Entrar" }).click();
  await expect(page.getByRole("alert")).toHaveText("Usuário ou senha incorretos.");
  await page.screenshot({ path: "screenshots/02-login-erro.png", fullPage: true });

  await page.getByLabel("Senha").fill("senha-e2e-1234");
  await page.getByRole("button", { name: "Entrar" }).click();
  await expect(page.getByText("Nenhuma conta de e-mail ainda")).toBeVisible();
  await page.screenshot({ path: "screenshots/03-inicio.png", fullPage: true });

  await page.reload();
  await expect(page.getByText("Nenhuma conta de e-mail ainda")).toBeVisible();

  await page.getByRole("button", { name: "Sair" }).click();
  await expect(page.getByRole("button", { name: "Entrar" })).toBeVisible();
});

test("tela de login no celular", async ({ browser }) => {
  const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
  await page.goto("/");
  await expect(page.getByRole("button", { name: "Entrar" })).toBeVisible();
  await page.screenshot({ path: "screenshots/04-login-celular.png", fullPage: true });
  await page.close();
});
