import { expect, test } from "@playwright/test";
import { ImapFlow } from "imapflow";
import nodemailer from "nodemailer";

/** Fluxo com o GreenMail: adicionar conta, ver pastas e lista. Roda só com GREENMAIL_HOST definido (CI). */
const HOST = process.env.GREENMAIL_HOST;
const IMAP_PORT = process.env.GREENMAIL_IMAP_PORT ?? "3143";
const SMTP_PORT = Number(process.env.GREENMAIL_SMTP_PORT ?? 3025);

test.skip(!HOST, "GREENMAIL_HOST não definido");

test("adicionar conta e ver a caixa de entrada (com prints)", async ({ page }) => {
  // Usuário criado no GreenMail (-Dgreenmail.users=e2e:senha-e2e@exemplo.com.br, login = e-mail).
  const mailbox = "e2e@exemplo.com.br";
  const mailPassword = "senha-e2e";
  const imap = new ImapFlow({
    host: HOST!,
    port: Number(IMAP_PORT),
    secure: false,
    doSTARTTLS: false,
    auth: { user: mailbox, pass: mailPassword },
    logger: false,
  });
  await imap.connect();
  const lock = await imap.getMailboxLock("INBOX");
  try {
    if (imap.mailbox && imap.mailbox.exists > 0) await imap.messageDelete("1:*");
  } finally {
    lock.release();
  }
  await imap.logout();

  const transport = nodemailer.createTransport({
    host: HOST,
    port: SMTP_PORT,
    secure: false,
    ignoreTLS: true,
    auth: { user: mailbox, pass: mailPassword },
  });
  const mails = [
    { from: "Maria Souza <maria@exemplo.com.br>", subject: "Reunião de quinta — pauta e ações" },
    { from: "Banco <no-reply@banco.com.br>", subject: "Sua fatura chegou", pdf: true },
    { from: "João Gonçalves <joao@exemplo.com.br>", subject: "Orçamento aprovado ✅" },
  ];
  for (const [i, m] of mails.entries()) {
    await transport.sendMail({
      from: m.from,
      to: mailbox,
      subject: m.subject,
      text: "Olá! Texto com acentuação: café, pão, ação.",
      attachments: m.pdf ? [{ filename: "fatura.pdf", content: Buffer.from("%PDF-1.4") }] : undefined,
      date: new Date(Date.now() - (mails.length - i) * 3_600_000),
    });
  }
  transport.close();

  await page.goto("/");
  await page.getByLabel("Usuário").fill("admin");
  await page.getByLabel("Senha").fill("senha-e2e-1234");
  await page.getByRole("button", { name: "Entrar" }).click();
  await expect(page.getByText("Nenhuma conta de e-mail ainda")).toBeVisible();

  const form = page.getByRole("form", { name: "Conta de e-mail" });
  await form.getByLabel("Provedor").selectOption("custom");
  await form.getByLabel("E-mail").fill(mailbox);
  await form.getByLabel("Nome da conta").fill("Teste");
  await form.getByLabel("Senha").fill(mailPassword);
  for (const [which, port] of [
    ["IMAP", IMAP_PORT],
    ["SMTP", String(SMTP_PORT)],
  ] as const) {
    await form.getByLabel(`Servidor ${which}`).fill(HOST!);
    await form.getByLabel(`Porta ${which}`).fill(port);
    await form.getByLabel(`Segurança ${which}`).selectOption("none");
  }
  await page.screenshot({ path: "screenshots/05-adicionar-conta.png", fullPage: true });

  await form.getByRole("button", { name: "Testar conexão" }).click();
  await expect(form.getByRole("status")).toContainText("IMAP: ✔ conectado");
  await expect(form.getByRole("status")).toContainText("SMTP: ✔ conectado");
  await page.screenshot({ path: "screenshots/06-conexao-ok.png", fullPage: true });

  await form.getByRole("button", { name: "Salvar conta" }).click();
  await expect(page.getByRole("button", { name: /Caixa de entrada/ })).toBeVisible();
  await expect(page.getByText("Reunião de quinta — pauta e ações")).toBeVisible();
  await expect(page.getByText("Orçamento aprovado ✅")).toBeVisible();
  await page.screenshot({ path: "screenshots/07-caixa-de-entrada.png", fullPage: true });

  await page.getByLabel("Buscar").fill("fatura");
  await page.getByRole("button", { name: "Buscar" }).click();
  await expect(page.getByText("Sua fatura chegou")).toBeVisible();
  await expect(page.getByText("Orçamento aprovado ✅")).toBeHidden();
  await page.screenshot({ path: "screenshots/08-busca.png", fullPage: true });

  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByLabel("Buscar").fill("");
  await page.getByRole("button", { name: "Buscar" }).click();
  await expect(page.getByText("Orçamento aprovado ✅")).toBeVisible();
  await page.screenshot({ path: "screenshots/09-caixa-celular.png", fullPage: true });

  await page.getByRole("button", { name: "Gerenciar contas" }).click();
  await expect(page.getByRole("heading", { name: "Contas de e-mail" })).toBeVisible();
  await page.screenshot({ path: "screenshots/10-contas.png", fullPage: true });
});
