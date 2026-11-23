import { expect, test, type Page } from "@playwright/test";
import { createServer, type Server, type Socket } from "node:net";

/**
 * W10: o SMTP não responde (como a KingHost bloqueada para o IP do servidor), o IMAP funciona.
 * Não precisa do GreenMail: o IMAP é um servidor falso mínimo e o SMTP é um socket que aceita e fica mudo.
 */
const IMAP_PORT = 13143;
const SMTP_PORT = 13025;

function listen(port: number, onConnect: (s: Socket) => void): Promise<Server> {
  const sockets = new Set<Socket>();
  const server = createServer((s) => {
    sockets.add(s);
    s.on("error", () => undefined);
    s.on("close", () => sockets.delete(s));
    onConnect(s);
  });
  server.on("close", () => sockets.forEach((s) => s.destroy()));
  return new Promise((resolve) => server.listen(port, "127.0.0.1", () => resolve(server)));
}

function fakeImap(s: Socket): void {
  s.write("* OK IMAP4rev1 pronto\r\n");
  let buf = "";
  s.on("data", (d) => {
    buf += d.toString("latin1");
    for (let i = buf.indexOf("\r\n"); i >= 0; i = buf.indexOf("\r\n")) {
      const [tag, cmd] = buf.slice(0, i).split(" ");
      buf = buf.slice(i + 2);
      const c = cmd?.toUpperCase();
      if (c === "CAPABILITY") s.write(`* CAPABILITY IMAP4rev1 AUTH=PLAIN\r\n${tag} OK ok\r\n`);
      else if (c === "LOGOUT") s.write(`* BYE\r\n${tag} OK tchau\r\n`);
      else if (c === "LIST") s.write(`* LIST (\\HasNoChildren) "/" "INBOX"\r\n${tag} OK ok\r\n`);
      else if (c === "SELECT" || c === "EXAMINE") {
        s.write(`* 0 EXISTS\r\n* OK [UIDVALIDITY 1] ok\r\n* OK [UIDNEXT 1] ok\r\n${tag} OK [READ-ONLY] ok\r\n`);
      } else s.write(`${tag} OK ok\r\n`);
    }
  });
}

/**
 * Entra e abre o formulário de nova conta, com ou sem contas já cadastradas (no CI o mail.spec deixa uma do GreenMail).
 * Espera a tela decidir: as contas carregam depois do login.
 */
async function openNewAccountForm(page: Page) {
  await page.goto("/");
  await page.getByLabel("Usuário").fill("admin");
  await page.getByLabel("Senha").fill("senha-e2e-1234");
  await page.getByRole("button", { name: "Entrar" }).click();
  const form = page.getByRole("form", { name: "Conta de e-mail" });
  const manage = page.getByRole("button", { name: "Gerenciar contas" });
  await expect(form.or(manage)).toBeVisible();
  if (await manage.isVisible()) {
    await manage.click();
    await page.getByRole("button", { name: "Adicionar conta" }).click();
  }
  await expect(form).toBeVisible();
  return form;
}

test.describe.configure({ mode: "serial" });

let imapServer: Server;
let smtpServer: Server;
test.beforeAll(async () => {
  imapServer = await listen(IMAP_PORT, fakeImap);
  smtpServer = await listen(SMTP_PORT, () => undefined);
});
test.afterAll(async () => {
  await new Promise((r) => imapServer.close(r));
  await new Promise((r) => smtpServer.close(r));
});

test("SMTP mudo: o teste termina, mostra cada resultado e permite salvar somente leitura (com prints)", async ({ page }) => {
  test.setTimeout(60_000);
  const form = await openNewAccountForm(page);
  await form.getByLabel("Provedor").selectOption("custom");
  await form.getByLabel("E-mail").fill("leitura@exemplo.com.br");
  await form.getByLabel("Nome da conta").fill("KingHost");
  await form.getByLabel("Senha").fill("senha-do-email");
  for (const [which, port] of [
    ["IMAP", String(IMAP_PORT)],
    ["SMTP", String(SMTP_PORT)],
  ] as const) {
    await form.getByLabel(`Servidor ${which}`).fill("127.0.0.1");
    await form.getByLabel(`Porta ${which}`).fill(port);
    await form.getByLabel(`Segurança ${which}`).selectOption("none");
  }

  await form.getByRole("button", { name: "Testar conexão" }).click();
  await expect(form.getByRole("button", { name: "Testando…" })).toBeVisible();
  const status = form.getByRole("status");
  await expect(status).toContainText("Recebimento: OK", { timeout: 15_000 });
  await expect(status).toContainText(`Envio: ✖ não conectou em 127.0.0.1:${SMTP_PORT} (tempo esgotado)`);
  await expect(form.getByRole("button", { name: "Testar conexão" })).toBeEnabled();
  await expect(form.getByRole("button", { name: "Salvar conta" })).toBeDisabled();
  await expect(form.getByText("O recebimento funciona, mas o envio não.")).toBeVisible();
  await page.screenshot({ path: "screenshots/11-smtp-falhou-somente-leitura.png", fullPage: true });

  await form.getByRole("button", { name: "Salvar como somente leitura" }).click();
  // Sem outras contas a tela já volta aos e-mails; com outras (CI), fica na lista de contas.
  const back = page.getByRole("button", { name: "Voltar aos e-mails" });
  await expect(page.getByLabel("Conta", { exact: true }).or(back)).toBeVisible();
  if (await back.isVisible()) await back.click();
  await page.getByLabel("Conta", { exact: true }).selectOption({ label: "KingHost (somente leitura)" });
  await expect(page.getByRole("button", { name: /Caixa de entrada/ })).toBeVisible();
  await expect(page.getByText("Conta somente leitura: o envio não está disponível.")).toBeVisible();

  await page.getByRole("button", { name: "✎ Escrever" }).click();
  const warning = page.getByRole("alert").filter({ hasText: "O envio não está disponível para esta conta." });
  await expect(warning).toBeVisible();
  await page.screenshot({ path: "screenshots/12-conta-somente-leitura-aviso.png", fullPage: true });

  // Caminho para corrigir: abre a edição dessa conta.
  await warning.getByRole("button", { name: "Editar servidores e testar de novo" }).click();
  await expect(page.getByRole("form", { name: "Conta de e-mail" })).toContainText("Editar KingHost");

  // Limpeza: remove a conta para não afetar os outros arquivos de teste.
  page.once("dialog", (d) => void d.accept());
  await page.getByRole("listitem").filter({ hasText: "leitura@exemplo.com.br" }).getByRole("button", { name: "Remover" }).click();
  await expect(page.getByText("leitura@exemplo.com.br")).toBeHidden();
});

test("IMAP e SMTP mudos: nenhum dos dois trava e a conta não pode ser salva", async ({ page }) => {
  test.setTimeout(60_000);
  const form = await openNewAccountForm(page);
  await form.getByLabel("Provedor").selectOption("custom");
  await form.getByLabel("E-mail").fill("mudo@exemplo.com.br");
  await form.getByLabel("Senha").fill("senha-do-email");
  for (const which of ["IMAP", "SMTP"] as const) {
    await form.getByLabel(`Servidor ${which}`).fill("127.0.0.1");
    await form.getByLabel(`Porta ${which}`).fill(String(SMTP_PORT));
    await form.getByLabel(`Segurança ${which}`).selectOption("none");
  }
  await form.getByRole("button", { name: "Testar conexão" }).click();
  const status = form.getByRole("status");
  await expect(status).toContainText(`Recebimento: ✖ não conectou em 127.0.0.1:${SMTP_PORT} (tempo esgotado)`, { timeout: 15_000 });
  await expect(status).toContainText("Envio: ✖ não conectou");
  await expect(form.getByRole("button", { name: "Salvar como somente leitura" })).toBeHidden();
  await expect(form.getByRole("button", { name: "Salvar conta" })).toBeDisabled();
});
