import { expect, test } from "@playwright/test";
import { ImapFlow } from "imapflow";
import { readFileSync } from "node:fs";

/**
 * Leitura de e-mail (W4). Roda depois de mail.spec (mesmo servidor e banco, workers: 1), que já cadastrou
 * a conta "Teste" do usuário e2e no GreenMail.
 */
const HOST = process.env.GREENMAIL_HOST;
const IMAP_PORT = Number(process.env.GREENMAIL_IMAP_PORT ?? 3143);

test.skip(!HOST, "GREENMAIL_HOST não definido");

const NEWSLETTER = [
  "From: Loja Exemplo <ofertas@loja.example>",
  "To: e2e@exemplo.com.br",
  "Subject: =?UTF-8?Q?Promo=C3=A7=C3=A3o_de_ver=C3=A3o_=E2=98=80=EF=B8=8F?=",
  "MIME-Version: 1.0",
  'Content-Type: multipart/mixed; boundary="mix"',
  "",
  "--mix",
  "Content-Type: text/html; charset=utf-8",
  "Content-Transfer-Encoding: 8bit",
  "",
  '<table width="100%" cellpadding="16"><tr><td style="background:#6b4eff;color:#fff;font-size:22px">' +
    "<b>Promoção de verão</b></td></tr><tr><td>" +
    "<p>Olá! Preparamos ofertas com até <b>40% de desconto</b> em cafeteiras e pães artesanais.</p>" +
    '<p><a href="https://loja.example/ofertas">Ver ofertas</a></p>' +
    '<img src="https://rastreio.example/pixel.gif" width="1" height="1">' +
    '<img src="https://loja.example/banner.png" alt="Banner da promoção">' +
    "<script>document.body.innerHTML='invadido'</script>" +
    "</td></tr></table>",
  "--mix",
  'Content-Type: application/pdf; name="catálogo.pdf"',
  "Content-Disposition: attachment; filename*=UTF-8''cat%C3%A1logo.pdf",
  "Content-Transfer-Encoding: base64",
  "",
  Buffer.from("%PDF-1.4 catálogo").toString("base64"),
  "--mix--",
  "",
].join("\r\n");

test("ler um e-mail HTML com anexo, estrela e exclusão (com prints)", async ({ page }) => {
  const imap = new ImapFlow({
    host: HOST!,
    port: IMAP_PORT,
    secure: false,
    doSTARTTLS: false,
    auth: { user: "e2e@exemplo.com.br", pass: "senha-e2e" },
    logger: false,
  });
  await imap.connect();
  await imap.append("INBOX", NEWSLETTER);
  await imap.logout();

  await page.goto("/");
  await page.getByLabel("Usuário").fill("admin");
  await page.getByLabel("Senha").fill("senha-e2e-1234");
  await page.getByRole("button", { name: "Entrar" }).click();

  await page.getByRole("button", { name: /Promoção de verão/ }).click();
  const reader = page.getByRole("article", { name: "Leitura do e-mail" });
  await expect(reader.getByRole("heading", { name: "Promoção de verão ☀️" })).toBeVisible();
  await expect(reader.getByRole("status")).toContainText("2 imagens externas foram bloqueadas");
  // O iframe carrega o corpo pela rota autenticada (navegação same-site: o cookie SameSite=Strict vai junto;
  // sem ele a rota daria 401 em JSON e o texto abaixo não apareceria).
  const body = page.frameLocator('iframe[title="Conteúdo do e-mail"]');
  await expect(body.getByText("40% de desconto")).toBeVisible();
  await expect(body.locator('img[src^="https:"]')).toHaveCount(0);
  // Abrir marca como lida (POST de flags depois do GET).
  await expect(page.getByRole("button", { name: /Promoção de verão/ })).not.toHaveClass(/unread/);
  await expect(body.getByText("invadido")).toHaveCount(0);
  await expect(reader.getByRole("link", { name: /catálogo\.pdf/ })).toBeVisible();
  await page.screenshot({ path: "screenshots/11-leitura.png", fullPage: true });

  // O nome vem do Content-Disposition (o Chromium local deste ambiente não repassa o nome ao Playwright,
  // então o nome é conferido no cabeçalho e o conteúdo no arquivo baixado).
  const link = reader.getByRole("link", { name: /catálogo\.pdf/ });
  const direct = await page.request.get((await link.getAttribute("href"))!);
  expect(direct.headers()["content-disposition"]).toBe(
    "attachment; filename=\"catalogo.pdf\"; filename*=UTF-8''cat%C3%A1logo.pdf",
  );
  const download = page.waitForEvent("download");
  await link.click();
  const file = await download;
  expect(readFileSync((await file.path())!, "utf8")).toBe("%PDF-1.4 catálogo");

  await reader.getByRole("button", { name: "Mostrar imagens" }).click();
  await expect(reader.getByRole("status")).toHaveCount(0);
  await expect(body.locator('img[src="https://loja.example/banner.png"]')).toHaveCount(1);

  await reader.getByRole("button", { name: "☆ Estrela" }).click();
  await expect(reader.getByRole("button", { name: "★ Com estrela" })).toBeVisible();
  await expect(page.getByRole("button", { name: /★ Promoção de verão/ })).toBeVisible();

  await page.setViewportSize({ width: 390, height: 844 });
  await page.screenshot({ path: "screenshots/12-leitura-celular.png", fullPage: true });
  await page.setViewportSize({ width: 1280, height: 800 });

  // Sem Lixeira no GreenMail: pede confirmação e exclui de vez.
  page.once("dialog", (dialog) => void dialog.accept());
  await reader.getByRole("button", { name: "Excluir" }).click();
  await expect(page.getByText("E-mail excluído.")).toBeVisible();
  await expect(page.getByRole("button", { name: /Promoção de verão/ })).toHaveCount(0);
  await page.screenshot({ path: "screenshots/13-apos-excluir.png", fullPage: true });
});
