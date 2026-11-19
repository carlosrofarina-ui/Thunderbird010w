import { expect, test } from "@playwright/test";
import { ImapFlow } from "imapflow";
import { simpleParser } from "mailparser";

/**
 * Escrita (W5). Roda depois de mail.spec/read.spec (mesmo servidor e banco, workers: 1), que já cadastraram
 * a conta "Teste" do usuário e2e no GreenMail. O e2e escreve para si mesmo e confere o que chegou.
 */
const HOST = process.env.GREENMAIL_HOST;
const IMAP_PORT = Number(process.env.GREENMAIL_IMAP_PORT ?? 3143);

test.skip(!HOST, "GREENMAIL_HOST não definido");

async function inboxSubjects(): Promise<{ subject: string; inReplyTo?: string; attachments: string[] }[]> {
  const imap = new ImapFlow({
    host: HOST!,
    port: IMAP_PORT,
    secure: false,
    doSTARTTLS: false,
    auth: { user: "e2e@exemplo.com.br", pass: "senha-e2e" },
    logger: false,
  });
  await imap.connect();
  try {
    const lock = await imap.getMailboxLock("INBOX", { readOnly: true });
    try {
      if (!imap.mailbox || imap.mailbox.exists === 0) return [];
      const msgs = await imap.fetchAll("1:*", { source: true });
      return Promise.all(
        msgs.map(async (m) => {
          const p = await simpleParser(m.source!);
          return { subject: p.subject ?? "", inReplyTo: p.inReplyTo, attachments: p.attachments.map((a) => a.filename ?? "") };
        }),
      );
    } finally {
      lock.release();
    }
  } finally {
    await imap.logout();
  }
}

test("escrever com anexo, responder e salvar rascunho (com prints)", async ({ page }) => {
  await page.goto("/");
  await page.getByLabel("Usuário").fill("admin");
  await page.getByLabel("Senha").fill("senha-e2e-1234");
  await page.getByRole("button", { name: "Entrar" }).click();

  await page.getByRole("button", { name: "✎ Escrever" }).click();
  const composer = page.getByRole("article", { name: "Nova mensagem" });
  await composer.getByLabel("Para").fill("E2E <e2e@exemplo.com.br>");
  await composer.getByLabel("Assunto").fill("Reunião de amanhã ☕");
  await composer.getByLabel("Mensagem").fill("Olá!\nConfirmo a reunião às 10h.\n<b>sem HTML</b>");
  await composer.getByLabel("Escolher arquivos").setInputFiles({
    name: "pauta-reunião.txt",
    mimeType: "text/plain",
    buffer: Buffer.from("1. Orçamento\n2. Prazos"),
  });
  await expect(composer.getByRole("list", { name: "Anexos" })).toContainText("pauta-reunião.txt");
  await page.screenshot({ path: "screenshots/14-escrever.png", fullPage: true });

  await composer.getByRole("button", { name: "Enviar" }).click();
  await expect(page.getByRole("status").filter({ hasText: "Mensagem enviada." })).toBeVisible();

  await expect
    .poll(async () => (await inboxSubjects()).find((m) => m.subject === "Reunião de amanhã ☕")?.attachments, { timeout: 10_000 })
    .toEqual(["pauta-reunião.txt"]);

  // Responder: abre a mensagem recebida e usa "Responder".
  await page.getByRole("button", { name: /Atualizar|Caixa de entrada/ }).first().click();
  await page.getByRole("button", { name: /Reunião de amanhã/ }).first().click();
  await page.getByRole("article", { name: "Leitura do e-mail" }).getByRole("button", { name: "Responder", exact: true }).click();
  const reply = page.getByRole("article", { name: "Responder" });
  await expect(reply.getByLabel("Assunto")).toHaveValue("Re: Reunião de amanhã ☕");
  await expect(reply.getByLabel("Para")).toHaveValue(/e2e@exemplo\.com\.br/);
  await expect(reply.getByLabel("Mensagem")).toHaveValue(/> Confirmo a reunião às 10h\./);
  await page.setViewportSize({ width: 390, height: 844 });
  await page.screenshot({ path: "screenshots/15-responder-celular.png", fullPage: true });
  await page.setViewportSize({ width: 1280, height: 800 });

  await reply.getByRole("button", { name: "Salvar rascunho" }).click();
  await expect(reply.getByRole("status")).toContainText("Rascunho salvo");
  await reply.getByRole("button", { name: "Enviar" }).click();
  await expect(page.getByRole("status").filter({ hasText: "Mensagem enviada." })).toBeVisible();

  await expect
    .poll(async () => (await inboxSubjects()).some((m) => m.subject === "Re: Reunião de amanhã ☕" && Boolean(m.inReplyTo)), {
      timeout: 10_000,
    })
    .toBe(true);
});
