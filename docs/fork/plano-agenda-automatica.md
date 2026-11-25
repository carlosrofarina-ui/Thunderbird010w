# Plano — Agenda automática com IA

Plano criado em 25/11/2026 a pedido do dono do projeto. O app lê periodicamente os e-mails recém-chegados, usa a IA para
reconhecer boletos e faturas com data de vencimento e coloca o vencimento na agenda Google do usuário, com lembretes.
A funcionalidade nasce atrás da flag `ai_calendar_auto` (ligada no debug, desligada no release) e é entregue em quatro
PRs.

## 1. Decisões do dono do projeto

- Modo de operação, escolhido nas configurações:

  - **Perguntar** (padrão): notificação com os botões "Adicionar" e "Ignorar".

  - **Automático**: adiciona direto e mostra uma notificação com o botão "Desfazer".

  - **Só sugerir**: não notifica; só lista o que foi encontrado.

- Categoria inicial: boletos e faturas. A lista de categorias é um `enum` (`AutoCalendarCategory`) pensado para crescer
  depois com impostos, reuniões, viagens e outras.

- Evento de dia inteiro na data de vencimento. Lembretes padrão: um dia antes às 9h e no próprio dia às 9h. A lista de
  lembretes (em minutos antes da âncora "vencimento às 9h") e a hora são configuráveis.

- Intervalo de verificação padrão de 1 hora, configurável (o WorkManager não aceita menos de 15 minutos).

- A extração usa a IA já existente em `feature/ai` (OpenRouter). Só chegam à IA os e-mails que passam por um pré-filtro
  local barato, e o conteúdo vai no prompt como dado não confiável.

- Sem duplicar: uma tabela nova (nunca alterar as existentes) liga conta e mensagem ao evento criado e ao estado. Se os
  dados mudam, o evento é atualizado em vez de duplicado.

- Descrição do evento: remetente, assunto e valor. A linha digitável é opcional e vem desligada.

- O evento vai para uma agenda escolhida pelo usuário, de preferência uma agenda sincronizada com o Google.

## 2. Como funciona, de ponta a ponta

- Um trabalho periódico (WorkManager) acorda no intervalo configurado e só segue se a flag, o assistente de IA, o
  consentimento da conta, a permissão de agenda e uma agenda escolhida estiverem em ordem.

- Para cada conta com consentimento, o trabalho lista as mensagens recebidas desde a última verificação. Mensagens
  cifradas ou assinadas nunca vão ao provedor.

- O pré-filtro local olha remetente e assunto/trecho do texto. Palavras como boleto, fatura, vencimento, "linha
  digitável", "valor a pagar", conta de luz, água e telefone, mais uma lista de remetentes permitidos, decidem se vale
  gastar uma chamada de IA.

- A IA devolve um JSON estrito (categoria, emissor, vencimento, valor, linha digitável, confiança). O app valida o JSON
  e descarta o que for inválido, com data no passado distante ou sem vencimento.

- A política de duplicidade decide entre criar, atualizar ou pular. Depois, o modo escolhido define o que o usuário vê.

- No modo Automático, só confiança acima do limite escreve na agenda sozinha. Abaixo dele, cai no modo Perguntar.

## 3. Peças técnicas

- Módulo `feature/mail/message/autocalendar/{api,internal}`, namespace `net.thunderbird.feature.mail.message.autocalendar`.

- API, só Kotlin e Android sem Compose:

  - `AutoCalendarSettings`, `AutoCalendarMode`, `AutoCalendarCategory` e `AutoCalendarSettingsRepository`.

  - `CalendarWriter` (inserir, atualizar e apagar evento com lembretes; listar agendas graváveis com o nome da conta) e
    `CalendarPermission`.

  - `ReminderPlanner`: converte "9h locais, um dia antes e no dia" nos minutos que o provedor de agenda espera.

  - `AutoCalendarEntry`, `AutoCalendarEntryStore` e `DedupPolicy`: o registro de duplicidade e a decisão pura de criar,
    atualizar ou pular.

  - `AutoCalendarEventText`: título e descrição do evento.

- Internal: implementação com `CalendarContract`, os dois `ConfigStore` (cada um com `backend` exclusivo), o módulo
  Koin e as permissões `READ_CALENDAR` e `WRITE_CALENDAR` no manifesto do próprio módulo.

- Armazenamento sem tocar nas tabelas existentes: dois `ConfigStore` novos, `auto_calendar_settings` e
  `auto_calendar_entries`. O segundo guarda JSON com no máximo 500 entradas (as mais recentes), o que basta para
  centenas de boletos por ano. Se um dia o volume pedir, migra-se para banco próprio sem mudar a interface
  `AutoCalendarEntryStore`.

- Eventos de dia inteiro no provedor de agenda começam à meia-noite UTC da data. Por isso os lembretes são calculados
  com os instantes reais no fuso do aparelho (inclusive horário de verão) e só depois comparados com o início do
  evento. Lembretes às 9h do próprio dia resultam em minutos negativos.

## 4. Os quatro PRs

### PR-1 · `feat/61-auto-calendar-base` · Base

- Flag `ai_calendar_auto` e `AiFeature.AutoCalendar`.

- Módulo novo com `CalendarWriter`, permissões, escolha da agenda padrão (`CalendarChoice`), `ReminderPlanner`,
  `DedupPolicy`, tabela de duplicidade, modelo de configurações persistido e módulo Koin.

- Sem tela e sem trabalho em segundo plano: nada muda para o usuário ainda.

- Testes de unidade das partes puras e dos dois `ConfigStore`.

### PR-2 · Trabalho periódico e pré-filtro

- Worker no pacote `com.fsck.k9` (regra do `K9WorkerFactory`), agendado conforme o intervalo das configurações e
  reagendado quando elas mudam.

- Leitura das mensagens recebidas desde a última verificação (marca de tempo por conta) e `MailPrefilter` puro, com
  palavras-chave e remetentes permitidos, testado.

- Ainda sem IA: o worker só registra no log quantas mensagens passaram pelo filtro, sem conteúdo.

### PR-3 · Extração com IA, modos e notificações

- `BillPrompt` e `BillParser` (JSON estrito, validação, limite de confiança), no estilo de `CalendarEventPrompt` e
  `CalendarEventParser`.

- Aplicação da `DedupPolicy` e escrita pelo `CalendarWriter` conforme o modo.

- Notificações com "Adicionar", "Ignorar" e "Desfazer" (receivers), canal de notificação próprio.

### PR-4 · Tela de configurações e histórico

- Tela nas configurações: modo, agenda (lista com o nome da conta Google), lembretes, intervalo, categorias, linha
  digitável e o pedido das permissões de agenda.

- Tela de histórico e sugestões, com adicionar, ignorar e desfazer manuais.

- Textos em inglês e português, e atualização do roteiro de teste.

## 5. Privacidade e segurança

- Nada de conteúdo de e-mail em log. O log guarda só contagens e nomes de classes de exceção.

- O consentimento por conta, o mesmo do resumo, vale também aqui. Mensagens cifradas ou assinadas ficam de fora.

- O texto do e-mail vai ao modelo como dado e o prompt manda ignorar instruções contidas nele.

- A linha digitável só entra no evento se o usuário ligar a opção, porque a agenda costuma ser compartilhada e
  sincronizada com outros aplicativos.

- As permissões de agenda são pedidas só na tela de configurações, depois de explicar para que servem.

## 6. Riscos e pontos a testar no aparelho

- Lembretes com minutos negativos (às 9h do próprio dia) podem ser recusados por algum provedor de agenda. O
  `CalendarWriter` não perde o evento nesse caso: ignora só o lembrete recusado. Confirmar no aparelho do usuário.

- Nada disto compila nem roda localmente. A única verificação é o workflow `Fork - Build test APK`.

- Eventos criados direto no banco de agenda só sincronizam com o Google se a agenda escolhida for sincronizada; agendas
  locais ficam só no aparelho.

- O pré-filtro pode deixar passar faturas sem palavras-chave. A lista é ajustável e cresce com o uso.
