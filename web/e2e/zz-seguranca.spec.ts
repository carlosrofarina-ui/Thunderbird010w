import { expect, test } from "@playwright/test";

test("painel de segurança, sessões, registro e CSP sem violações", async ({ page }) => {
  const violations: string[] = [];
  page.on("console", (m) => {
    if (/Content Security Policy|Refused to/i.test(m.text())) violations.push(m.text());
  });
  page.on("pageerror", (e) => violations.push(e.message));

  await page.goto("/");
  await page.getByLabel("Usuário").fill("admin");
  await page.getByLabel("Senha").fill("senha-e2e-1234");
  await page.getByRole("button", { name: "Entrar" }).click();
  await expect(page.getByRole("button", { name: "Segurança" })).toBeVisible();

  await page.getByRole("button", { name: "Segurança" }).click();
  const dialog = page.getByRole("dialog", { name: "Segurança" });
  await expect(dialog.getByText("Esta sessão")).toBeVisible();
  await expect(dialog.getByRole("heading", { name: "Usuários" })).toBeVisible();
  await expect(dialog.getByText(/^Login · admin/).first()).toBeVisible();
  await page.screenshot({ path: "screenshots/20-seguranca.png", fullPage: true });

  // Senha atual errada: erro em pt-BR, sem trocar nada.
  await dialog.getByLabel("Senha atual").fill("senha-errada-123");
  await dialog.getByLabel(/Nova senha/).fill("uma-nova-senha-longa-77");
  await dialog.getByRole("button", { name: "Trocar senha" }).click();
  await expect(dialog.getByText("A senha atual não confere.")).toBeVisible();

  // Cabeçalhos da tela principal.
  const res = await page.request.get("/");
  const csp = res.headers()["content-security-policy"];
  expect(csp).not.toContain("unsafe-inline");
  expect(res.headers()["permissions-policy"]).toContain("camera=()");

  // "Sair de todas as sessões" volta para a tela de login.
  await dialog.getByRole("button", { name: "Sair de todas as sessões" }).click();
  await expect(page.getByRole("button", { name: "Entrar" })).toBeVisible();

  expect(violations).toEqual([]);
});
