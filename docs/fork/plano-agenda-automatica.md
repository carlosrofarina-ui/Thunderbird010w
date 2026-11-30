# Plano — Agenda automática com IA

Plano criado em 25/11/2026 a pedido do dono do projeto. O app lê periodicamente os e-mails recém-chegados, usa a IA para
reconhecer boletos e faturas com data de vencimento e coloca o vencimento na agenda Google do usuário, com lembretes.
A funcionalidade nasce atrás da flag `ai_calendar_auto` (ligada no debug, desligada no release) e foi entregue em quatro
PRs; o PR-70 acrescentou as reuniões.

## 1. Decisões do dono do projeto

- Modo de operação, escolhido nas configurações:

  - **Perguntar** (padrão): notificação com os botões "Adicionar" e "Ignorar".

  - **Automático**: adiciona direto e mostra uma notificação com o botão "Desfazer".

  - **Só sugerir**: não notifica; só lista o que foi encontrado.

- Categoria inicial: boletos e faturas. A lista de categorias é um `enum` (`AutoCalendarCategory`) pensado para crescer
  depois com impostos, reuniões, viagens e outras.

- Evento com hora, no fuso do aparelho, das 9h às 9h30 da data de vencimento (a hora é configurável). Lembretes padrão:
  um dia antes às 9h e no próprio dia às 9h, ou seja, 1440 e 0 minutos antes do início. A lista de lembretes e a hora
  são configuráveis.

- Intervalo de verificação padrão de 1 hora, configurável (o WorkManager não aceita menos de 15 minutos).

- A extração usa a IA já existente em `feature/ai` (OpenRouter). Só chegam à IA os e-mails que passam por um pré-filtro
  local barato, e o conteúdo vai no prompt como dado não confiável.

- Sem duplicar: um registro novo, em `ConfigStore` próprio (nunca alterar as tabelas existentes), liga conta e mensagem
  ao evento criado e ao estado. Se os dados mudam, o evento é atualizado em vez de duplicado.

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

  - `ReminderPlanner`: valida e filtra os lembretes (de 0 a 40320 minutos, descartando os que já passaram).

  - `AutoCalendarEntry`, `AutoCalendarEntryStore` e `DedupPolicy`: o registro de duplicidade e a decisão pura de criar,
    atualizar ou pular.

  - `AutoCalendarEventText`: título e descrição do evento.

- Internal: implementação com `CalendarContract`, os dois `ConfigStore` (cada um com `backend` exclusivo), o módulo
  Koin e as permissões `READ_CALENDAR` e `WRITE_CALENDAR` no manifesto do próprio módulo.

- Armazenamento sem tocar nas tabelas existentes: dois `ConfigStore` novos, `auto_calendar_settings` e
  `auto_calendar_entries`. O segundo guarda JSON com no máximo 500 entradas (as mais recentes), o que basta para
  centenas de boletos por ano. Se um dia o volume pedir, migra-se para banco próprio sem mudar a interface
  `AutoCalendarEntryStore`.

- O evento tem hora (e não é de dia inteiro) justamente para que todo lembrete seja um número positivo de minutos antes
  do início, que é o que o provedor de agenda aceita sem surpresas. `EVENT_TIMEZONE` é o fuso do aparelho. Os instantes
  dos lembretes são calculados no relógio local, então "um dia antes às 9h" continua às 9h na virada do horário de
  verão.

## 4. Os quatro PRs

### PR-1 · `feat/61-auto-calendar-base` · Base

- Flag `ai_calendar_auto` e `AiFeature.AutoCalendar`.

- Módulo novo com `CalendarWriter`, permissões, escolha da agenda padrão (`CalendarChoice`), `ReminderPlanner`,
  `DedupPolicy`, registro de duplicidade, modelo de configurações persistido e módulo Koin.

- Sem tela e sem trabalho em segundo plano: nada muda para o usuário ainda.

- Testes de unidade das partes puras e dos dois `ConfigStore`.

### PR-2 · `feat/62-auto-calendar-worker` · Trabalho periódico e pré-filtro

- `AutoCalendarWorker` no pacote `com.fsck.k9.ui.autocalendar` (regra do `K9WorkerFactory`), sem restrição de rede
  porque só lê o banco local. `AutoCalendarScheduler` agenda o trabalho periódico com o intervalo das configurações
  (padrão 60 minutos, mínimo 15), reagenda quando elas mudam e cancela quando a flag, o assistente de IA ou o novo
  campo `enabled` das configurações (padrão desligado) estão desligados. A decisão é a função pura
  `AutoCalendarScanPlan.scheduleFor`.

- `AutoCalendarScanner` lê, por conta, as mensagens da Caixa de entrada recebidas desde o cursor da conta, sempre do
  banco local (`AutoCalendarMailbox`, implementado por `LegacyAutoCalendarMailbox`, que usa a data interna de
  recebimento e não a do remetente). O limite é de 50 por execução, dividido entre as contas (mínimo de 10 por
  conta). O cursor guarda uma sobreposição de 24 horas; as mensagens já avaliadas não gastam o limite. Se o limite é
  atingido, o cursor continua da última mensagem lida, sem pular as de mesma data, e as já avaliadas são filtradas.

- `BillPrefilter` puro: palavras-chave com peso, casadas como palavra inteira (sem "faturamento" nem "convence"), sem
  acento e sem diferenciar maiúsculas, limite de 3 pontos; um remetente permitido baixa o limite para 2; um remetente
  ignorado nunca passa. "Boleto" sozinho vale 2, "fatura" mais "fechou", "chegou" ou "disponível" passa, e há termos
  para cobrança, mensalidade, condomínio, IPTU, IPVA e "vence dia"; "pagamento" é sinal fraco. Remetentes são
  endereços ou domínios, nas novas configurações `allowedSenders` e `ignoredSenders`.

- Saída: os candidatos vão para `AutoCalendarScanStore` (`ConfigStore` novo com `backend` `auto_calendar_scan`): o
  cursor por conta e a lista de `PendingBillMessage` (conta, id da mensagem, data, motivo; no máximo 200, sem assunto,
  remetente nem texto). Não se usou o `AutoCalendarEntryStore` porque uma entrada exige vencimento e categoria, que só
  existem depois da IA; o PR-3 lê os pendentes, extrai, grava a entrada e chama `markEvaluated` também para o que descartar.

- Ainda sem IA e sem escrita na agenda. O log tem só as contagens de mensagens lidas e de candidatas.

### PR-3 · `feat/63-auto-calendar-ai` · Extração com IA, modos e notificações

- `feature/ai`: `AiBillExtractor` (api) e `DefaultAiBillExtractor` (internal), que checa flag `ai_calendar_auto`,
  configuração do assistente e consentimento da conta antes de qualquer chamada. `BillPrompt` (texto do e-mail vai
  como dado; o prompt manda ignorar instruções dele) e `BillParser` (JSON estrito, categoria `bill`, emissor e
  vencimento obrigatórios, vencimento entre 30 dias no passado e 2 anos no futuro, confiança de 0,6 a 1, valor em
  vários formatos, linha digitável só se parecer uma).

- `autocalendar:api`: `AutoCalendarProcessor` lê os pendentes (mais antigos primeiro), carrega o texto localmente
  (`BillMessageSource`), chama o `BillExtractor`, aplica a `DedupPolicy` e a `AutoCalendarDecider`: Automático com
  confiança de 0,85 ou mais e agenda escolhida adiciona direto; abaixo disso vira Perguntar; Só sugerir grava sem
  notificar; evento já adicionado com dados novos é atualizado. Descartados (não é boleto, duplicado, vencido,
  categoria desligada, cifrado ou assinado) saem dos pendentes e entram em `markEvaluated`. No máximo 10 chamadas de IA
  por execução; falha do provedor ou assistente desligado para a execução e deixa o resto pendente; sem consentimento
  a mensagem fica pendente sem enviar nada. `AutoCalendarEntryActions` faz adicionar, ignorar e desfazer.

- `AutoCalendarEntry` ganhou `sender`, `subject` e `paymentCode` (opcionais, a linha digitável só é guardada com a
  opção ligada) para a descrição do evento quando o usuário toca em "Adicionar" depois.

- `legacy/ui/legacy`: o worker chama o processador depois do scan; `AutoCalendarNotifications` (canal próprio
  `auto_calendar`, botões Adicionar/Ignorar para sugestões e Desfazer para adicionados, só emissor, valor e vencimento
  na notificação), `AutoCalendarActionReceiver` no manifest do módulo, `LegacyBillMessageSource` (detecta cifrado ou
  assinado com `MessageCryptoStructureDetector`) e `AiBillExtractorAdapter`.

- Sem tela de configurações: `enabled` e o modo ainda só mudam por código até o PR-4.

### PR-4 · `feat/64-auto-calendar-settings` · Tela de configurações e histórico (feito)

- Tela nas configurações: modo, agenda (lista com o nome da conta Google), lembretes, intervalo, categorias, linha
  digitável e o pedido das permissões de agenda.

- Tela de histórico e sugestões, com adicionar, ignorar e desfazer manuais.

- Textos em inglês e português, e atualização do roteiro de teste.

O que foi feito: as telas ficam em `feature/ai/internal` (pacote `autocalendar`), com rotas `AutoCalendarRoute.Settings`
e `AutoCalendarRoute.History` em `feature/ai/api`, registradas no `FeatureLauncherNavHost`. O ponto de entrada é um
botão "Agenda automática" na tela do assistente de IA, só visível com a flag `ai_calendar_auto`. A tela pede
`READ/WRITE_CALENDAR` só depois de explicar, e o botão de ligar só vale com a permissão; `POST_NOTIFICATIONS` é pedido
no Android 13+ quando o modo é Perguntar ou Automático. As escolhas são salvas na hora (sem botão Salvar). O histórico
usa `AutoCalendarEntryActions` e cancela a notificação da entrada. Não ficou configurável a hora do lembrete
(`reminderHour`, padrão 9h), nem as listas de remetentes permitidos e ignorados.

### PR-70 · `feat/70-auto-calendar-meetings` · Reuniões e compromissos

Nova categoria `AutoCalendarCategory.Meetings("meetings")`, desligada por padrão, ao lado de "Boletos e faturas" (os dois
interruptores são independentes). Mesma flag `ai_calendar_auto`, mesmo modo (Automático, Perguntar, Só sugerir) e mesma
agenda dos boletos.

- **Pré-filtro** (`MeetingPrefilter`, local e puro): anexo com palavra de convite (a leitura do `.ics` vem depois) ou
  palavras-chave pt/en (reunião, convite, meeting, call, videochamada, links do Teams, Zoom e Google Meet) somadas a
  sinais de data e hora ("amanhã", "10/12", "às 15h", "3pm"). "Reunião" sozinha, sem data ou hora, não passa. Respeita
  remetentes ignorados e permitidos. Uma mensagem pode ser candidata a boleto e a reunião: cada categoria tem seu
  registro de pendente (`PendingBillMessage.category`, campo novo e opcional no JSON; ausente = boleto) e sua entrada
  (a chave da entrada de reunião é o id da mensagem mais o sufixo `|meeting`, ver `MeetingKeys`).
- **Convites `.ics`** são lidos sem IA, com o `IcsParser` (que agora também devolve `UID`, `SEQUENCE` e cancelamento por
  `METHOD:CANCEL` ou `STATUS:CANCELLED`). `MeetingInviteDecider` decide: convite novo, atualização (mesmo UID e
  `SEQUENCE` maior: o evento é atualizado), cancelamento (o evento é removido e a entrada vira `Cancelled`; se a
  remoção falhar, a entrada fica cancelada mesmo assim e guarda o id do evento) ou ignorar (versão antiga, evento de dia
  inteiro, convite que o usuário ignorou). Cancelamento e atualização notificam "Reunião cancelada" e "Reunião
  atualizada".
- **Reunião no texto**: `AiMeetingExtractor` (`MeetingPrompt` e `MeetingParser`, no estilo do boleto). Exige data e
  hora de início; duração do e-mail ou 60 minutos; título e local ou link da chamada; confiança mínima 0,6 e, no modo
  Automático, 0,85, como nos boletos. As mesmas regras de privacidade valem: consentimento da conta, cifradas e
  assinadas fora, prompt manda ignorar instruções do e-mail, nada de conteúdo no log.
- **Evento**: no horário real (o `.ics` já vem convertido para o fuso do aparelho), com a duração, o local e marcado
  como ocupado. Lembretes próprios (`meetingReminderMinutes`, padrão 15 minutos antes; opções 0, 10, 15, 30 e 60).
- **Deduplicação**: por UID quando há; sem UID, por título normalizado mais início (`AutoCalendarCandidate.fingerprint`).
- **Dados salvos**: `AutoCalendarEntry` ganha o tipo pela `candidate.category` (atalho `entry.category`) e os detalhes
  da reunião em `candidate.meeting` (chaves novas e opcionais no JSON: `start`, `duration`, `location`, `uid`,
  `sequence`). Dados antigos continuam legíveis; chave de categoria desconhecida é ignorada e a ausência da lista
  significa só boletos.
- Tela de configurações: interruptor "Reuniões e compromissos" e seção de lembretes das reuniões. Histórico: mostra o
  tipo (boleto ou reunião), o início e o local; estado novo "Cancelada pelo remetente".

## 5. Privacidade e segurança

- Nada de conteúdo de e-mail em log. O log guarda só contagens e nomes de classes de exceção.

- O consentimento por conta, o mesmo do resumo, vale também aqui. Mensagens cifradas ou assinadas ficam de fora.

- O texto do e-mail vai ao modelo como dado e o prompt manda ignorar instruções contidas nele.

- A linha digitável só entra no evento se o usuário ligar a opção, porque a agenda costuma ser compartilhada e
  sincronizada com outros aplicativos.

- As permissões de agenda são pedidas só na tela de configurações, depois de explicar para que servem.

## 6. Riscos e pontos a testar no aparelho

- Se o provedor de agenda recusar algum lembrete, o `CalendarWriter` não perde o evento: ignora só o lembrete
  recusado. Confirmar no aparelho do usuário.

- Um evento apagado pelo usuário fica marcado como apagado no provedor até a próxima sincronização. Atualizar e apagar
  só agem em eventos não apagados e devolvem "não encontrado" nos demais.

- Nada disto compila nem roda localmente. A única verificação é o workflow `Fork - Build test APK`.

- Eventos criados direto no banco de agenda só sincronizam com o Google se a agenda escolhida for sincronizada; agendas
  locais ficam só no aparelho.

- O pré-filtro pode deixar passar faturas sem palavras-chave. A lista é ajustável e cresce com o uso.

