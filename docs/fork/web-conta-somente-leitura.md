# MandAI Web — conta somente leitura (PR-59 / W10)

Problema real: a conta KingHost recebe (IMAP `imap.kinghost.net:993` OK), mas o SMTP (`smtp.kinghost.net` 465/587) é
bloqueado para o IP do servidor: a conexão TCP nunca responde (sem RST). Antes, "Testar conexão" ficava em
"Testando…" e a conta não podia ser salva.

## Teste de conexão (`POST /api/accounts/test`)

- IMAP e SMTP são testados **em paralelo e separados**; cada um devolve `{ ok }` ou `{ ok: false, code, message }`.
- Cada parte tem **prazo total** (`MailOptions.testTimeoutMs`, padrão 20 s), além dos timeouts de conexão/saudação/socket
  que o IMAP (imapflow) e o SMTP (nodemailer) já recebiam (`connectionTimeoutMs` 15 s, `greetingTimeout` 15 s,
  `socketTimeout` 60 s). O prazo total cobre o caso de vários IPs por nome, em que as tentativas somariam mais que isso.
- Estourou o prazo (ou o timeout de conexão): `code: "tempo_esgotado"` e mensagem
  `não conectou em <host>:<porta> (tempo esgotado)`.
- A tela mostra `Recebimento: OK` / `Envio: ✖ não conectou em smtp.kinghost.net:465 (tempo esgotado)` e ainda cancela o
  pedido sozinha após 30 s (`TEST_ABORT_MS`), então nunca fica em "Testando…".
- O resultado do teste vale só para os dados do formulário em que foi feito: mudou algo, o resultado some.

## Salvar

|  Resultado do teste  |                                      O que a tela permite                                       |
|----------------------|-------------------------------------------------------------------------------------------------|
| IMAP e SMTP ok       | Salvar conta (envio habilitado; numa conta somente leitura, isso libera o envio)                |
| IMAP ok, SMTP falhou | Só **Salvar como somente leitura** (aviso e botão explícitos). "Salvar conta" fica desabilitado |
| IMAP falhou          | Não salva (o botão de salvar fica desabilitado até um teste novo)                               |
| Sem teste            | Salvar conta, como antes (uma conta já somente leitura continua assim)                          |

O servidor guarda a escolha do usuário (`readOnly` no corpo de `POST /api/accounts` e `PUT /api/accounts/:id`); ele não
refaz o teste. Ausente/`false` = envio habilitado.

## Comportamento de uma conta somente leitura

- Listar pastas, listar e ler mensagens, buscar, estrela/lida e exclusão funcionam normalmente.
- Escrever, responder, responder a todos, encaminhar e "Sugerir resposta" (IA) mostram o aviso "O envio não está
  disponível para esta conta" com o botão **Editar servidores e testar de novo** (abre a edição da conta).
- Barra "Conta somente leitura" na lista, selo na tela de contas e "(somente leitura)" no seletor de conta.
- `POST /api/accounts/:id/send` responde `409 { error: "conta_somente_leitura" }` sem abrir conexão (defesa no servidor).
- Rascunhos usam só o IMAP e continuam permitidos pela API; a tela não os oferece nessas contas.

## Banco

Migração 5: tabela nova `mail_account_readonly(account_id PRIMARY KEY → mail_accounts ON DELETE CASCADE)`. A tabela
`mail_accounts` não muda; contas existentes não têm linha ali e seguem com envio habilitado. Segurança (CSRF, sessão,
criptografia das senhas, limites de teste) não mudou.

## Testes

- `server/test/readonly.test.ts`: SMTP mudo (servidor TCP que aceita e não responde), prazo total, IMAP mudo,
  salvar somente leitura, 409 no envio, migração a partir do estado anterior.
- `e2e/w10-somente-leitura.spec.ts`: tela completa com IMAP falso + SMTP mudo (não precisa de GreenMail); gera os prints
  `11-smtp-falhou-somente-leitura.png` e `12-conta-somente-leitura-aviso.png`.

