# Guia de continuação

Documento de passagem de bastão. Descreve onde o trabalho parou, como ele é feito neste fork e o que vem a seguir,
com detalhe suficiente para continuar sem o histórico da conversa anterior. O plano geral está em
[`plano-implementacao.md`](plano-implementacao.md).

Atualizado em 12/11/2026, depois do merge do PR-04.

## 1. Estado atual

Atualizado em 13/11/2026. Todos os PRs do plano (PR-00 a PR-16) foram implementados; os itens 17 a 30 são sugestões
ainda não aprovadas pelo usuário.

|                    PR do plano                    |          PR no GitHub           |                                 Situação                                  |
|---------------------------------------------------|---------------------------------|---------------------------------------------------------------------------|
| PR-00 Preparar o fork                             | #1                              | Integrado, testado no aparelho                                            |
| PR-01 Módulos e flags                             | #2                              | Integrado                                                                 |
| PR-02 Provedor e configurações                    | #3                              | Integrado, testado no aparelho                                            |
| PR-03 Resumir com IA                              | #4                              | Integrado, testado no aparelho                                            |
| PR-04 Escrever com IA                             | #5, #7                          | Integrado, testado no aparelho (saudação e texto enxuto corrigidos no #7) |
| PR-05 Refinar o texto                             | #9                              | Integrado                                                                 |
| PR-10 Aviso de `no-reply`                         | #8                              | Integrado                                                                 |
| PR-06 Fixar mensagens                             | #10                             | Integrado                                                                 |
| PR-07 Adiar mensagens                             | #11                             | Integrado                                                                 |
| PR-08 Envio agendado                              | #12                             | Integrado                                                                 |
| PR-09 Desfazer envio                              | #13                             | Integrado                                                                 |
| PR-11 Central Copiloto                            | #14                             | Integrado                                                                 |
| PR-12 a PR-16 Atalhos e perguntas do Copiloto     | #16 (substitui #15)             | Integrado                                                                 |
| PR-17 Marca MandAI                                | #18, #19                        | Integrado                                                                 |
| PR-31 Botão "Resumir esta conversa" e ícone de IA | #21                             | Ver o PR                                                                  |
| PR-32 Logo da empresa do remetente na lista       | Ver o PR `feat/32-sender-logos` | Ver o PR                                                                  |

Desde o PR #7 o usuário autorizou integrar sem esperar o teste dele. Por isso, do PR-05 em diante nada foi testado no
aparelho. O roteiro único está em [`roteiro-de-teste.md`](roteiro-de-teste.md); as correções vêm depois desse teste.

### Pendências do usuário

- ~~Cadastrar o secret~~ feito em 12/11/2026. O primeiro APK assinado com ele exige uma última desinstalação.
  Instrução original: cadastrar o secret `FORK_DEBUG_KEYSTORE_BASE64` (Settings → Secrets and variables → Actions). O arquivo com o valor
  foi entregue a ele na primeira sessão e não existe mais em nenhum outro lugar. Sem o secret, cada APK sai com uma
  chave diferente e ele precisa desinstalar o anterior, perdendo a chave de API salva no app. Se ele não tiver mais o
  arquivo, gere outro keystore de depuração (alias `androiddebugkey`, senhas `android`) e entregue o Base64.
- Conferir em `https://github.com/settings/billing` os minutos e o armazenamento de Actions usados. O repositório é
  privado e a cota é limitada. Ele ainda não informou os números.
- O final da chave de API dele apareceu em uma captura de tela. Foi sugerido gerar outra chave no OpenRouter.

## 2. Como o trabalho é feito aqui

### Ciclo de um PR

1. `git fetch origin develop` e criar `feat/NN-nome` a partir de `origin/develop`.
2. Escrever o código e os testes. Atualizar a seção do PR em `plano-implementacao.md` com o que foi de fato feito.
3. Commit em Conventional Commits, push, abrir o PR contra `develop` seguindo `.github/pull_request_template.md`.
   O corpo do PR é em português e tem: descrição, limitações, comandos executados pelo CI, o que não foi executado,
   roteiro de teste manual com resultado esperado, riscos, como reverter, divulgação de uso de IA.
4. Acompanhar o workflow `Fork - Build test APK`. Se falhar, ler o log, corrigir e enviar de novo.
5. Com o build verde, passar ao usuário o link da execução, o nome do artefato (`MandAI-debug-<número>`) e o
   roteiro de teste.
6. Merge com squash só quando ele pedir. Depois do merge, a próxima branch parte de novo de `origin/develop`.

### O que o CI verifica e o que não verifica

- Verifica: `./gradlew :app-thunderbird:assembleFullDebug -Pminify=false` e as tarefas listadas em
  `.github/fork-test-tasks.txt` (hoje `:feature:ai:internal:testDebugUnitTest`). Cada módulo novo com testes
  acrescenta a sua tarefa a esse arquivo.
- Não verifica: `detekt`, `spotlessCheck`, `lint`, os testes dos outros módulos e o `app-k9mail`. Os workflows
  originais estão desligados no fork por uma condição `github.repository == 'thunderbird/thunderbird-android'`.
- Os testes unitários usam substitutos em memória. Tela, navegação, armazenamento real e Android Keystore só são
  exercitados no aparelho do usuário. Um build verde não prova que a tela funciona.
- Exceção (PR-43): o módulo de IA tem testes de tela em Compose com Robolectric, sem emulador, que rodam dentro de
  `:feature:ai:internal:testDebugUnitTest` (`AiSummaryContentTest`, `CopilotContentTest`). Eles seguem a base
  `ComposeTest` de `core/ui/compose/testing` e desenham os componentes com estado falso (sem Koin nem rede). Cobrem o
  que aparece e os cliques; navegação real e o app inteiro continuam sendo testados só no aparelho.
- Um build leva de 7 a 23 minutos e consome a cota do usuário. Evite builds desnecessários: junte correções em um
  push, e lembre que PRs que só mudam `.md` não disparam o workflow.
- Os APKs ficam guardados por 2 dias.

### Checagens de qualidade (PR-45)

Workflow `Fork - Quality checks` (`.github/workflows/fork-quality.yml`) roda `spotlessCheck` e `detekt` em paralelo
ao build do APK. Desde o PR-46 as duas checagens são **obrigatórias**: qualquer achado reprova o PR. O resumo aparece
na página da execução e o relatório do Detekt fica no artefato `quality-reports-N`.

Como corrigir um achado:

- Spotless: rode `./gradlew spotlessApply` (no CI, se não houver Gradle local) e faça commit do resultado.
- Detekt: corrija de verdade (quebrar linha, extrair constante, dividir função, reduzir `return`, registrar a exceção
  em log ou nomear a variável do `catch` como `ignored`/`expected` com um comentário). Quando a refatoração piorar a
  leitura, use um `@Suppress("Regra")` pontual na função ou classe. Não use baseline para código do fork nem afrouxe
  os limites do `config/detekt/detekt.yml`.

### Autorização permanente do usuário (12/11/2026)

O usuário autorizou seguir implementando os PRs do plano **sem esperar o teste dele**: com o build verde, faça o
merge com squash e passe ao próximo. Os testes no aparelho ficam para o fim, e o que não funcionar é corrigido em uma
rodada só. Ao terminar cada PR, mande a ele uma linha com o número do PR e o nome do artefato do APK.

### O usuário

- Não é programador de Android. Testa pelo celular, baixando o APK da página do build. Cada rodada custa tempo a ele;
  por isso, antes de pedir um teste, revise o caminho de execução inteiro em busca de falhas em tempo de execução.
- Quer mensagens curtas, em português, dizendo o que mudou, o que testar e o que ainda não foi verificado.
- Decisões já tomadas por ele estão na seção 11 do plano. Não as reabra.

## 3. Mapa do que existe

### Módulos próprios

- `feature/ai/api` — contratos públicos, namespace `net.thunderbird.feature.ai`, prefixo de recursos `ai_`:
  - `AiFeature`, `AiFeatureAvailability` — disponibilidade por flag.
  - `AiTextGenerator`, `AiTextRequest`, `AiTextResult`, `AiError` — geração de texto em streaming.
  - `AiMessageSummary` — composable do resumo, usado na leitura de mensagem.
  - `AiComposeAssistant` — composable do painel de redação.
  - `navigation/AiSettingsRoute`, `AiSettingsNavigation` — rota da tela de configurações.
- `feature/ai/internal` — implementação, namespace `net.thunderbird.feature.ai.internal`, prefixo `ai_internal_`:
  - `client/` — `OpenAiCompatibleChatClient` (OkHttp, SSE, erros tipados).
  - `settings/` — `AiSettings`, repositório, `ConfigStore` (`ai`/`settings`), `AndroidKeystoreSecretCipher`.
  - `summary/` — resumo (ViewModel, UI) e `AiConsentRepository` (`ConfigStore` `ai_consent`/`consent`).
  - `compose/` — painel "Escrever com IA" (ViewModel, UI).
  - `ui/` — tela de configurações e `aiErrorMessage`.
  - `FeatureAiModule.kt` — módulo Koin `featureAiModule`, incluído em `AppCommonFeatureModule.kt`.

### Pontos de contato com o código original

|                                                          Arquivo                                                           |                                O que foi acrescentado                                 |
|----------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------|
| `settings.gradle.kts`                                                                                                      | `:feature:ai:api`, `:feature:ai:internal`                                             |
| `app-common/build.gradle.kts`, `.../AppCommonFeatureModule.kt`                                                             | dependência e inclusão do módulo Koin                                                 |
| `config/featureflag/thunderbird_mobile_featureflag.catalog.json`                                                           | 8 flags; `ai_assistant`, `ai_summarize`, `ai_compose` ligadas no debug do Thunderbird |
| `feature/launcher` (`FeatureLauncherTarget.kt`, `FeatureLauncherNavHost.kt`, `build.gradle.kts`)                           | destino `AiSettings`                                                                  |
| `legacy/ui/legacy/build.gradle.kts`                                                                                        | dependência de `feature.ai.api`                                                       |
| `.../res/xml/general_settings.xml`, `.../settings/general/GeneralSettingsFragment.kt`                                      | item "Assistente de IA"                                                               |
| `.../res/layout/message.xml`, `.../messageview/MessageViewFragment.kt`                                                     | `ComposeView` e `showAiSummary`                                                       |
| `.../res/menu/message_compose_option.xml`, `.../activity/MessageCompose.java`, `.../activity/compose/AiComposeFragment.kt` | botão e painel de redação                                                             |
| `.github/workflows/*.yml`, `.github/fork-test-tasks.txt`                                                                   | workflow do fork e workflows originais desligados                                     |

Ao sincronizar com o projeto original (PR `main → develop`), esses são os arquivos onde pode haver conflito.

### Lembrete de acompanhamento (PR-69)

- Módulos `feature/mail/message/followup/{api,internal}`; flag `follow_up_reminder`. `FollowUpPolicy` (api) decide
  entre esperar, descartar (houve resposta) e notificar; `DefaultFollowUpReminderStore` guarda os lembretes num
  `ConfigStore` (`follow_up`/`reminders`).
- Legado: `ui/followup/` (`FollowUpScheduler`, `FollowUpWorker`, `FollowUpDialog`), item "Lembrar se ninguém
  responder" no menu da redação e agendamento no `SendMessageTask`. O worker usa `MessageStore.hasReplyTo`, que
  consulta as tabelas `messages`/`threads`/`folders` já existentes (sem alterar o banco), e notifica em canal próprio.

### Notificações: "✨ Resumir" e push na Caixa de entrada (PR-37)

- Flag `notification_ai_summary`: `AiSummaryNotificationActionProvider` (legacy/ui) entra no
  `SingleMessageNotificationCreator` pelo gancho `NotificationExtraActionProvider` (legacy/core, opcional no Koin).
  A ação vai primeiro e corta uma das ações padrão, porque o Android mostra só três. O toque chega em
  `AiSummaryNotificationReceiver` (`goAsync`, limite de 45 s), que lê o texto pelo `CopilotMailbox`, chama
  `AiMessageTextSummarizer` (feature/ai) e reconstrói a mesma notificação com `Notification.Builder.recoverBuilder`,
  trocando o texto expandido, sem tocar som de novo. Sem consentimento da conta, a notificação explica como liberar.
- Flag `inbox_push_default`: `DefaultSpecialFolderUpdater` liga o push da Caixa de entrada quando a conta é
  configurada. Contas antigas não mudam; o push delas se liga em Configurações da pasta.

### Permissões ao abrir o app (PR-38)

Flag `startup_permissions`. `StartupPermissionsHelper` (legacy/ui, chamado no `onCreate` do `MessageHomeActivity`)
pede uma única vez a permissão de notificações (Android 13+) e, em seguida, explica e abre o pedido do sistema para
rodar sem restrição de bateria (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`). O que já foi perguntado fica em
SharedPreferences `mandai_startup_permissions`. Atenção para a Play Store: essa permissão só é aceita para apps
cuja função principal precisa dela; e-mail com push costuma ser aceito, mas precisa de justificativa no envio.

Observação: o push da Caixa de entrada já é ligado por padrão na criação da conta (flag original
`push_enabled_on_inbox_by_default`); o atraso de notificação visto pelo usuário vem da otimização de bateria.

### Acentos em e-mails sem charset (PR-41)

`CharsetSupport.readToString` (mail/common) caía em US-ASCII quando a parte não declarava charset, virando todo acento
em `�` (visto em e-mails de sistemas, ex.: ESC Construtora). Agora, só nesse caminho de fallback, lê os bytes e usa
UTF-8 quando são UTF-8 válido, senão Windows-1252 (cobre o português). Conteúdo ASCII puro e partes com charset
declarado não mudam. Sem feature flag: é correção localizada numa biblioteca pura (mail/common), confinada ao caminho
que já estava quebrado; para reverter, basta reverter o PR.

### Ofuscação no build de release (PR-40)

Para dificultar engenharia reversa, o `-dontobfuscate` foi removido de
`app-thunderbird/proguard-rules.pro`. A ofuscação do R8 (renomear classes, métodos e campos) agora fica ligada nos
builds de release/beta/daily (`minify=true`); o APK de teste `fullDebug` continua sem ofuscação e sem minify.

Regras keep adicionadas para não quebrar em tempo de execução:
- regras oficiais da `kotlinx.serialization` (o arquivo só tinha `-dontwarn`, insuficiente) e `-keepattributes
RuntimeVisibleAnnotations,AnnotationDefault`;
- os DTOs serializados do cliente de IA (`OpenAiCompatibleChatClient$*`) e as rotas de navegação
(`feature.ai.navigation.**`);
- o `AiSummaryNotificationReceiver`, instanciado pelo Android por nome.
Mantidos `SourceFile,LineNumberTable` + `-renamesourcefileattribute SourceFile`, para as pilhas de erro
continuarem mapeáveis pelo `mapping.txt` gerado em cada build de release. Não foi usado `-repackageclasses ''`
porque quebraria o carregamento por caminho relativo do `PublicSuffixDatabase` do OkHttp.

**Risco:** o CI do fork só compila o `fullDebug` sem minify, então ele **não exercita** esta configuração. Problemas
de ofuscação só aparecem em tempo de execução, num build de release real (quando existir a assinatura de produção).
Validar no aparelho antes de distribuir: adicionar conta por OAuth, resumir com IA e abrir a notificação com "Resumir".

### Convites de reunião .ics (PR-44)

Flag `calendar_invites`. Módulo `feature/mail/message/invite/api`: `IcsParser` (leitor mínimo de RFC 5545 para o
primeiro VEVENT: linhas dobradas, `TZID` IANA ou do Windows/Outlook, horário UTC `Z`, dia inteiro, `DURATION`,
texto escapado), `InviteCard` (Compose) e `CalendarIntents.insertEvent` (abre o app de agenda pré-preenchido, sem
permissão de calendário). Na leitura, `MessageViewFragment.showCalendarInvite` procura com `CalendarInviteFinder`
uma parte `text/calendar`/`application/ics` ou anexo `.ics` já baixado e mostra o cartão no `ComposeView`
`calendar_invite_compose_view` (acima do resumo). Mensagens criptografadas ficam de fora. Responder
Aceitar/Recusar ao organizador (iMIP REPLY) ainda não foi feito.

### Adicionar à agenda (PR-42)

Flag `ai_calendar_event` (`AiFeature.CalendarEvent`). Na leitura da mensagem, abaixo do resumo, o botão "Adicionar à
agenda" (`calendar/AiCalendarAction`) pede à IA um evento em JSON (`CalendarEventPrompt`, com a data e hora de hoje
para resolver "amanhã", "dia 17" etc.), lê a resposta com `CalendarEventParser` (aceita bloco de código, sem hora vira
dia inteiro, sem fim vira 1 h) e abre o app de agenda com `Intent.ACTION_INSERT` pré-preenchido. Quem salva é o app de
agenda: o MandAI não pede permissão de calendário e o usuário escolhe a agenda lá. Usa o mesmo consentimento por conta
do resumo. Próximo passo planejado: convites `.ics` anexados (aceitar/recusar).

### Traduzir mensagem (PR-65)

Flag `ai_translate` (`AiFeature.Translate`, ligada só no debug). Na leitura da mensagem, entre o resumo e "Adicionar à
agenda", o botão "Traduzir" (`translate/AiTranslateAction`) manda o texto ao provedor, com a instrução de traduzir para
o idioma do aparelho (`DeviceLanguageProvider`) e de ignorar ordens do e-mail, e mostra o resultado num cartão com
"Ver original". Sem detecção de idioma: o botão fica sempre disponível (o modelo devolve o texto igual se já estiver no
idioma do aparelho). Mesmo consentimento por conta do resumo; mensagens cifradas/assinadas nem chegam aqui.

### Modelos de resposta (PR-47)

Flag `reply_templates`. Módulo `feature/mail/message/replytemplate/{api,internal}`: `ReplyTemplateStore` guarda a
lista de modelos {id, título, texto} em JSON num ConfigStore com backend próprio `message_reply_templates`. Na primeira
leitura grava 3 modelos padrão em pt-BR; se o usuário apagar todos, eles não voltam (`isSeeded`). Na redação, o item
"Modelos de resposta" do menu ⋮ (`MessageCompose` + `ReplyTemplateDialogs`) insere o texto no cursor e permite criar,
editar e excluir modelos. Leitura e escrita bloqueiam (`runBlocking`), como no alfinete; os dados são pequenos.

### AssistAI (PR-34)

A central "Copiloto" passou a se chamar **AssistAI** (strings `ai_copilot_action` e `ai_internal_copilot_title`). O
atalho fica visível na barra da lista de mensagens com o ícone "AI ✨" (`ic_ai_label`), atrás da flag `copilot_hub`.
A tela tem visual de conversa: saudação em balão, atalhos como chips com ícone e a pergunta fixa embaixo com botão
de enviar. "Ler novos e-mails" abre o resumo dos não lidos (`CopilotDigestViewModel`): últimos 5/10/20 não lidos
(`CopilotMailbox.findLatestUnread`), texto completo via `loadMessageText` (cai na prévia se o corpo não estiver
baixado), um resumo curto por e-mail, gerado um de cada vez, e botão "Abrir e-mail". Usa o mesmo consentimento por
conta do resumo de mensagem.

### Sem referências ao Thunderbird (PR-35)

- Flag `thundermail_onboarding_enabled` com padrão `false`: some o painel "Entrar com Thundermail" / "Escaneie o QR
  code" da configuração de conta e das boas-vindas.
- Nova flag `thunderbird_desktop_import` (padrão `false`): esconde o cartão "Já usa o Thunderbird no computador?"
  em `TbOnboardingMigrationScreen`.
- Link "artigo de suporte" do login Google (`GoogleSignInSupportText`) e botão "Saiba mais" da tela de push
  (`PushInfoFragment`) ocultos, porque apontam para páginas do Thunderbird/Mozilla.
- Textos restantes sobrescritos em `app-thunderbird/src/main/res/values{,-pt,-pt-rBR}/mandai_branding.xml`.
- Ficam de propósito: a atribuição Apache 2.0 no "Sobre" e nas boas-vindas, o servidor de autoconfiguração
  `autoconfig.thunderbird.net` e o nome `ehlo.thunderbird.net` no SMTP (técnicos, não aparecem na tela).

### Menu lateral (PR-36)

Flag `drawer_polish` (ligada no debug). `DrawerConfig.polishFolders` é preenchido pelo
`NavigationDrawerConfigLoader` (app-common) a partir da flag. No drawer, `DrawerFolderPolish` reconhece as pastas
especiais pelo papel (Enviados, Rascunhos, Lixeira, Spam, Arquivo) e as do Gmail pelo nome ("All Mail", "Starred",
"Important"), mostra nome em português e ícone próprio e as coloca no topo nesta ordem: Caixa de entrada, Com
estrela, Importantes, Enviados, Rascunhos, Caixa de saída, Todos os e-mails, Arquivo, Spam, Lixeira. Só a lista de
primeiro nível é reordenada. Com a flag desligada nada muda.

### Logo do remetente (PR-32)

`feature/mail/message/senderlogo/{api,internal}`, flag `sender_logos`. O `ContactImageBitmapDecoder` (lista legada)
tenta, nesta ordem: foto do contato → logo do site do domínio do remetente → letra. O domínio é reduzido ao
registrável (sem subdomínios) e provedores gratuitos (Gmail, Outlook.com, UOL…) ficam de fora. Os ícones vêm do
HTML da página inicial (`<link rel="apple-touch-icon"|"icon">`), depois `/apple-touch-icon.png` e `/favicon.ico`.
Cache em `cacheDir/sender_logos` (logos 30 dias, ausência 7 dias). Privacidade: o app faz um acesso ao site da
empresa remetente uma vez por domínio, o que um remetente poderia notar; por isso só o domínio registrável é usado.

### Contas Gmail e Outlook (PR-19 a PR-23)

Planejado em [`plano-gmail-outlook.md`](plano-gmail-outlook.md). Aguarda as decisões do dono do projeto listadas
lá (applicationId, domínio, contas de desenvolvedor, público inicial).

### Marca MandAI (PR-17)

O app se chama **MandAI**. A troca foi feita sem editar textos das bibliotecas, sempre que possível:

- Nome: `app-thunderbird/src/*/res/values/strings.xml` (`app_name`, `brand_name`).
- Ícone: `mipmap-*/ic_launcher*.png` e `mipmap-anydpi-v26/ic_launcher.xml` em `app-thunderbird/src/main/res`, gerados
  a partir do PNG enviado pelo usuário. O logo da tela "Sobre" e dos atalhos é `drawable/ic_app_logo.png`, que
  sobrescreve o vetor do tema. O logo das telas Compose (boas-vindas, configuração de conta) é
  `components/ui/bolt/.../composeResources/drawable/bolt_thunderbird_logo.png`.
- Textos: `app-thunderbird/src/main/res/values{,-pt,-pt-rBR}/mandai_branding.xml` sobrescreve strings das bibliotecas
  (autores, URLs, cabeçalho `User-Agent` dos e-mails, boas-vindas). URLs vazias escondem a seção "Projeto" do "Sobre".
  Outros idiomas ainda podem mostrar "Thunderbird" em textos secundários.
- Doação: o app usa `feature:funding:noop` em todas as variantes, então "Apoie o ..." não aparece.
- O `applicationId` continua `net.thunderbird.android` de propósito: trocá-lo obriga a desinstalar o app, refazer as
  contas e quebra os redirecionamentos OAuth configurados em `TbOAuthConfigurationFactory`. Se o usuário pedir, mude
  em `app-thunderbird/build.gradle.kts` e nos quatro `TbOAuthConfigurationFactory.kt`.
- A atribuição ao Thunderbird (licença Apache 2.0) precisa continuar no "Sobre" e nas boas-vindas.

### Agrupamento de e-mails automáticos (PR-48)

Flag `group_automated` (ligada só no debug). `MessageListLoader.withAutomatedGrouped()` usa a função pura
`groupAutomated` (`legacy/ui/legacy/.../messagelist/AutomatedMessageGrouping.kt`, testes em
`AutomatedMessageGroupingTest`): remetentes "no-reply" (detectados por `NoReplyAddress`) com 3 ou mais mensagens viram
uma linha só, a primeira na ordem da lista, com "+N" ao lado do nome. Mensagens com estrela ou fixadas nunca somem nem
contam. Tocar na linha expande aquele remetente até o app ser fechado (`AutomatedGroupExpansion`, só em memória).
Limitação: a lista em Compose (flag `use_compose_for_message_list_items`) mostra o endereço, não o nome, então o "+N"
só aparece na lista clássica.

### Agenda automática com IA (PR-61, parte 1 de 4)

Flag `ai_calendar_auto` (`AiFeature.AutoCalendar`, ligada só no debug). Plano completo e os quatro PRs em
[`plano-agenda-automatica.md`](plano-agenda-automatica.md). Esta parte é só a base, sem tela nem trabalho em segundo
plano. Módulo `feature/mail/message/autocalendar/{api,internal}`:

- `api`: `AutoCalendarSettings` (modo Perguntar/Automático/Só sugerir, agenda, lembretes em minutos, intervalo,
  categorias, linha digitável), `CalendarWriter`, `CalendarPermission`, `ReminderPlanner` (só valida e filtra os
  lembretes; o evento tem hora, 9h às 9h30 do vencimento no fuso do aparelho, então os minutos são sempre
  positivos), `CalendarChoice`, `DedupPolicy`, `AutoCalendarEntryStore` e `AutoCalendarEventText`. Tudo puro e testado em `:feature:mail:message:autocalendar:api`.
- `internal`: `AndroidCalendarWriter` (`CalendarContract`), `AndroidCalendarPermission`, dois `ConfigStore` com
  `backend` exclusivo (`auto_calendar_settings`, `auto_calendar_entries`; as entradas são JSON, no máximo 500) e o módulo
  Koin `featureAutoCalendarModule`. As permissões `READ_CALENDAR`/`WRITE_CALENDAR` ficam no manifesto deste módulo.
- Não existe tabela nova de banco: a duplicidade usa o `ConfigStore` para não tocar nas tabelas originais.
- Risco a confirmar no aparelho: se o provedor recusar um lembrete, o writer ignora só esse lembrete e mantém o evento.

#### Agenda automática, parte 2 de 4 (PR-62)

Trabalho periódico e pré-filtro, ainda sem IA e sem escrever na agenda. Ver o PR-2 em
[`plano-agenda-automatica.md`](plano-agenda-automatica.md).

- `api`: `BillPrefilter`, `AutoCalendarScanPlan` (cursor, intervalo e decisão de agendar), `AutoCalendarScanner`,
  `AutoCalendarScanStore` e `AutoCalendarMailbox`. As configurações ganharam `enabled` (desligado), `allowedSenders` e
  `ignoredSenders`.

- `internal`: `AutoCalendarScanStore` num `ConfigStore` de `backend` exclusivo `auto_calendar_scan` (cursor por conta,
  até 1000 mensagens já avaliadas e até 200 pendentes de IA; o PR-3 usa `markEvaluated`).

- `legacy/ui/legacy` (pacote `com.fsck.k9.ui.autocalendar`): `AutoCalendarWorker`, `AutoCalendarScheduler` (iniciado no
  `onCreate` do `BaseApplication`) e `LegacyAutoCalendarMailbox`. O worker foi acrescentado aos dois
  `DependencyInjectionTest`.

- Limitação conhecida: a tela de configurações é o PR-4; até lá `enabled` só muda por código, então nada roda no
  aparelho.

#### Agenda automática, parte 3 de 4 (PR-63)

Extração com IA, modos e notificações. Detalhes na seção PR-3 de [`plano-agenda-automatica.md`](plano-agenda-automatica.md).

- `feature/ai`: `AiBillExtractor`, `BillPrompt`, `BillParser`, `DefaultAiBillExtractor` (consentimento, flag e
  configuração checados ali).
- `autocalendar:api`: `AutoCalendarProcessor`, `AutoCalendarDecider`, `AutoCalendarEntryActions`,
  `AutoCalendarEvents`, interfaces `BillMessageSource`, `BillExtractor` e `AutoCalendarNotifier`.
- `legacy/ui/legacy` (pacote `com.fsck.k9.ui.autocalendar`): `AutoCalendarActionReceiver` (manifest do módulo),
  `AutoCalendarNotifications` (canal `auto_calendar`), `LegacyBillMessageSource`, `AiBillExtractorAdapter`.
- Os testes novos estão em módulos que o `.github/fork-test-tasks.txt` já roda. Ainda sem tela: PR-4.

#### Agenda automática, parte 4 de 4 (PR-64)

Telas de configurações e de histórico. Ver o PR-4 em [`plano-agenda-automatica.md`](plano-agenda-automatica.md).

- `feature/ai/api`: `AutoCalendarRoute` (`Settings`, `History`) e `AutoCalendarNavigation`.
- `feature/ai/internal` (pacote `autocalendar`): contratos, ViewModels e telas de configurações e histórico; textos
  `ai_internal_autocal_*`. O módulo passou a depender de `autocalendar:api`; as dependências vindas do Koin do
  legado (`AutoCalendarEntryActions`, `AutoCalendarNotifier`) entram em `extraTypes` do `FeatureAiModuleKtTest`.
- Entrada: botão na tela `AiSettingsScreen`, via `onFinish` do `AiSettingsNavigation` (o launcher navega para
  `AutoCalendarRoute.Settings`). Alvos `FeatureLauncherTarget.AutoCalendarSettings` e `AutoCalendarHistory` existem
  para abrir as telas direto.
- Os testes novos rodam em `:feature:ai:internal:testDebugUnitTest`, que já está em `.github/fork-test-tasks.txt`.

#### Resumo de conversa (PR-72)

Plano em [`docs/plans/72.md`](../plans/72.md). Flag `ai_thread_summary` (ligada por padrão) + interruptor
`isThreadSummaryEnabled` nas configurações de IA (chave `ai_thread_summary_enabled`, padrão ligado).

- `feature/ai/api`: `AiThreadMessage` e os parâmetros `threadKey`/`threadMessagesProvider` em `AiMessageSummary.Content`.
- `feature/ai/internal/thread`: `ThreadSummaryPrompt` (orçamento de 24 mil caracteres, mantém as mais recentes),
  `ThreadSummaryParser` (seções `[SUMMARY]`, `[DECISIONS]`, `[PENDING]`, `[OWNERS]`, aceita nomes em português),
  `InMemoryAiThreadSummaryCache` (por conversa, invalida pela impressão digital), `AiThreadSummaryViewModel` e o
  composable `AiThreadSummaryAction`, renderizado por `DefaultAiMessageSummary`.
- Legado: `MessageViewFragment.loadAiThreadMessages` lê até 30 mensagens da thread com
  `MessageListRepository.getThread`, `MessagingController.loadMessage` e `MessageFulltextCreator`, ignorando
  cifradas/assinadas. A ação some quando a mensagem não tem thread.

#### Agenda automática: reuniões e compromissos (PR-70)

Categoria `AutoCalendarCategory.Meetings`. Ver o PR-70 em [`plano-agenda-automatica.md`](plano-agenda-automatica.md).

- `autocalendar:api`: `MeetingPrefilter`, `Meetings.kt` (`MeetingDetails`, `MeetingInvite`, `MeetingExtractor`,
  `MeetingKeys`, `MeetingInviteDecider`), campo `meeting` em `AutoCalendarCandidate`, estado `Cancelled`,
  `AutoCalendarEntryActions.cancelMeeting`, `AutoCalendarEvent` com minuto, duração, local e "ocupado", e
  `AutoCalendarSettings.meetingReminderMinutes`. O `AutoCalendarProcessor` tem um ramo próprio para reuniões (convite
  sem IA, texto com `MeetingExtractor`, que é opcional no construtor).
- `invite:api`: `CalendarInvite` ganhou `uid`, `sequence` e `isCancelled` (com valores padrão).
- `feature/ai`: `AiMeetingExtractor` (api) e `DefaultAiMeetingExtractor`, `MeetingPrompt`, `MeetingParser` (pacote
  `meeting`). Usa a flag `ai_calendar_auto`.
- Legado: `AiMeetingExtractorAdapter`, `LegacyBillMessageSource` (também lê o `.ics`, já fora da IA),
  `LegacyAutoCalendarMailbox` (passa `hasAttachments`), notificações de reunião (sugestão, adicionada, atualizada e
  cancelada) e textos em `mandai_notification_strings.xml`.
- Armadilha: a mensagem pode ser boleto e reunião ao mesmo tempo, então a chave de pendente e de entrada da reunião
  leva o sufixo `|meeting` (`MeetingKeys`). Quem lê a mensagem (`BillMessageSource.load`) recebe o id sem o sufixo;
  nunca passe a chave da entrada para `MessageReference.parse`.
- Os testes novos rodam em módulos que o `.github/fork-test-tasks.txt` já lista.

### Backup e restauração das configurações (PR-78)

Plano em [`docs/plans/78.md`](../plans/78.md). Flag `mandai_backup` (desligada por padrão, ligada no debug), item
"Backup do MandAI" em Configurações e tela Compose com duas seções: exportar e importar.

- Arquivo JSON próprio (`mandai-backup-AAAAMMDD-HHMM.json`), com `format`/`version`; não usa o XML herdado do K-9.
  Ele cobre as configurações de IA, agenda automática (modos, regras e até 500 entradas de histórico), tarefas
  extraídas (até 500), modelos de resposta, follow-ups e briefing do dia.
- Sem senha, a chave de API e os tokens do Telegram ficam fora do arquivo. Com a opção marcada, a senha (mínimo 8
  caracteres) é obrigatória e o payload inteiro é cifrado com PBKDF2WithHmacSHA256 (210 mil iterações) + AES-256-GCM.
- A importação decodifica e valida datas/enums antes de escrever; mostra as seções e as contagens e só restaura depois
  de "Substituir configurações". Um import sem segredos preserva a chave/tokens já instalados.
- Código em `feature/ai/internal/backup`; a tela abre por `FeatureLauncherTarget.MandaiBackup`. O WhatsApp não tem
  configuração persistida e o consentimento por conta (`ai_consent`) fica de fora.

### Uso e custo da IA (PR-80)

Plano em [`docs/plans/80.md`](../plans/80.md). Flag `ai_usage` (ligada só no debug). O ponto único é o
`OpenAiCompatibleChatClient`, que passa a pedir `usage` ao OpenRouter (`usage.include` e `stream_options.include_usage`)
e chama `AiUsageRecorder`. O custo do provedor vence; sem ele, o `AiPriceTable` estima por caracteres divididos por 4.
O histórico fica num `ConfigStore` com backend exclusivo `ai_usage` (até 2000 chamadas, só função, modelo, tokens e
custo). `DefaultAiTextGenerator` aplica o teto de `AiSettings.monthlyLimitUsd`: em 100% bloqueia só as funções
automáticas (`AiPurpose.isAutomatic`: agenda automática, tarefas, briefing e phishing) e avisa uma vez por mês em 80%
com notificação local. As ações manuais continuam, porque o toque do usuário é a confirmação. A tela "Uso da IA" abre
por um botão na tela de configurações de IA e mostra total do mês, por função e por dia, com o campo do teto e o botão
de limpar histórico.

### Cancelar assinatura com 1 toque (PR-81)

Plano em [`docs/plans/81.md`](../plans/81.md). Flag `subscription_manager` (desligada por padrão, ligada no debug) e
item "Assinaturas" em Configurações.

- Módulo `feature/mail/message/subscription/{api,internal}`: `ListUnsubscribeParser` (RFC 2369 e 8058; HTTPS
  one-click vence, depois `mailto:`, depois link HTTPS), agrupamento por remetente no espírito do PR-48,
  `SubscriptionRepository`/`UnsubscribeSender` como contratos, histórico de cancelados em `ConfigStore` com backend
  exclusivo `subscriptions` (até 500) e tela Compose em MVI.
- Leitura da mensagem: o item "Cancelar assinatura" lê `List-Unsubscribe`/`List-Unsubscribe-Post`, pede confirmação
  e só então faz o POST `List-Unsubscribe=One-Click`, envia o e-mail de cancelamento pela identidade padrão da conta
  ou abre o link no navegador. Links do corpo nunca são seguidos e nada acontece sem confirmação.
- Tela "Assinaturas": remetentes da Caixa de entrada com a contagem dos últimos 30 dias, seleção em lote com
  confirmação, opção de mover os e-mails do remetente para a lixeira e lista de já cancelados com "Limpar histórico".
- Limitações: a varredura lê só a Caixa de entrada e guarda até 1000 mensagens por conta; o `mailto:` é enviado em
  segundo plano e não fica nos Enviados; remetentes que só oferecem página precisam do toque no navegador.

### Busca em linguagem natural (PR-82)

Flag `ai_search` (ligada só no debug). O ícone ✨ ao lado do campo de busca da lista abre uma folha onde o usuário
descreve o que procura. A IA recebe só a pergunta e a data de hoje, e devolve um JSON com remetente, destinatário,
palavras, período absoluto, anexo/tipo, não lido, com estrela, pasta e conta. O JSON é validado em
`AiSearchFilterParser` (aceita bloco de código e datas relativas) antes de virar filtros; a folha mostra os chips,
que podem ser removidos, limpos ou editados por um diálogo. Sem chave ou com o teto do PR-80 atingido, a folha já
abre em modo de busca comum com aviso.

- `feature/ai/api/search`: `AiSearchFilters`, `AiSearchConditions`, `AiSearchAssistant` e `AiSearchRequest`;
  `AiPurpose.Search` é a função registrada no relatório de uso do PR-80.
- `feature/ai/internal/search`: prompt, leitor de datas, parser, ViewModel MVI, chips e a folha Compose.
- `feature/search/impl-legacy`: dois atributos de intervalo (`GREATER_THAN_OR_EQUAL`, `LESS_THAN_OR_EQUAL`) e o campo
  `ATTACHMENT_NAME` (nome de anexo), usados pelos filtros de período e tipo de arquivo.
- Legado: `AiSearchFragment` e `AiSearchLocalSearchFactory` montam um `LocalMessageSearch` e chamam
  `MessageHomeActivity.actionDisplaySearch`; o item `ai_search` entrou nos dois menus da lista de mensagens.
- Limitações: a busca remota (servidor) não recebe os filtros, só a local; pasta é limitada às pastas especiais
  (Caixa de entrada, Enviados, Rascunhos, Lixeira, Arquivo, Spam, Caixa de saída); o tipo de anexo casa pelo nome do
  arquivo, não pelo conteúdo. Os testes novos rodam em `:feature:ai:api`, `:feature:ai:internal` e
  `:feature:search:impl-legacy`.

### Regras automáticas por IA (PR-83)

Plano em [`docs/plans/83.md`](../plans/83.md). Flag `ai_rules` (desligada por padrão, ligada no debug). O usuário
escreve uma regra em texto livre, a IA devolve condições (remetente/domínio, palavras do assunto, anexo e categoria
semântica opcional) e uma ação (mover para pasta, marcar lido, estrela, arquivar), e a tela mostra a interpretação
para confirmar antes de salvar.

- `feature/mail/message/rule/{api,internal}`: modelo e motor puros (`RuleConditions`, `RuleEngine`), leitor e
  executor por interface, stores em `ConfigStore` com backends exclusivos `mail_rules`, `mail_rule_history` e
  `mail_rule_scan`. A varredura reaproveita as funções puras de `AutoCalendarScanPlan` (PR-62).
- `feature/ai/internal/rule`: interpretação do texto (`AiRuleParser`), classificação semântica com consentimento da
  conta e a tela Compose (lista, editor com revisão, teste dos últimos 50 e histórico com desfazer). Usa
  `AiPurpose.Rules`, automática, então respeita o teto do PR-80.
- Legado (`com.fsck.k9.ui.rule`): `LegacyRuleMailbox`, `LegacyRuleActionExecutor` (ações pelo `MessagingController`),
  `MailRuleWorker` (nome `mail_rule_scan`, a cada 15 min) e `MailRuleScheduler`, iniciado no `BaseApplication`.
- Regras só com condições determinísticas nunca chamam a IA; a categoria semântica envia remetente, assunto e até
  400 caracteres do trecho, depois do consentimento. Nenhuma regra exclui ou envia e-mail. O desfazer localiza a
  mensagem pelo `Message-ID` na pasta de destino; se o servidor tiver mudado o UID de outro jeito, informa falha.
- Os testes novos rodam em `:feature:mail:message:rule:api`, `:feature:mail:message:rule:internal` e
  `:feature:ai:internal`.

### Anexos inteligentes (PR-84)

Plano em [`docs/plans/84.md`](../plans/84.md). Flag `ai_attachments` (ligada só no debug). Na lista de anexos da
leitura ("Ver todos os anexos"), cada PDF, TXT, CSV ou XLSX ganha "✨ Resumir anexo". O toque baixa o anexo (se
preciso) e o texto é extraído no aparelho: PDF com PDFBox-Android (Apache 2.0; `PdfRenderer` não extrai texto),
XLSX descompactado como ZIP + XML e TXT/CSV decodificados em UTF-8 com queda para Windows-1252. Limites: 24 MB de
arquivo, 30 páginas de PDF e 12 mil caracteres.

- Só o texto extraído (truncado) vai ao provedor, com o consentimento por conta do resumo e a função
  `AiPurpose.Attachment` no relatório de custo do PR-80. No teto mensal, a IA não é chamada e um aviso aparece.
- Boletos e notas fiscais são lidos localmente, mesmo sem IA: linha digitável de 47 dígitos (módulo 10 por campo e
  módulo 11 no dígito geral), arrecadação de 48 (módulo 10/11 por bloco) e chave de acesso de NF-e (módulo 11),
  sempre com validação dos dígitos verificadores. O cartão mostra valor, vencimento, beneficiário e o código, com
  "Copiar código" e "Adicionar vencimento à agenda" (app de agenda pré-preenchido, como no PR-42/PR-61).
- Mensagens cifradas/assinadas e anexos bloqueados ficam de fora; o arquivo binário nunca é enviado.
- Limitações: PDF protegido ou com texto em imagem não é lido; XLSX lê só a primeira planilha; a linha digitável
  precisa estar no texto (digitalizada como imagem não é reconhecida). Os testes novos rodam em
  `:feature:ai:api` e `:feature:ai:internal`.

### Assinaturas por conta e por contexto (PR-86)

Plano em [`docs/plans/86.md`](../plans/86.md). Flag `signature_manager` (desligada por padrão, ligada no debug), item
"Assinaturas" em Configurações.

- Módulo `feature/mail/message/signature/{api,internal}`: catálogo por conta em `ConfigStore` com backend exclusivo
  `message_signatures`, várias assinaturas nomeadas (texto ou HTML), padrões para mensagem nova e para
  resposta/encaminhamento (a "Curta"), regras por domínio do destinatário e tela Compose em MVI.
- Migração sem perda: a assinatura atual de cada identidade vira uma entrada "Padrão" (ou "Padrão (email)" quando há
  mais de uma), preservando corpo e HTML; rodar de novo não duplica. Identidade com a assinatura desligada não vira
  padrão, para não ativar sozinha algo que o usuário havia desligado. A "Padrão" da identidade é usada quando não há
  padrão de conta escolhido.
- Ordem do resolvedor: regra de domínio > padrão de resposta > padrão de mensagem nova > Padrão da identidade. A regra
  casa o domínio exato ou subdomínios (`rh.empresa.com.br`), nunca `empresa.com.br.evil.com`.
- IA opcional por conta (`AiPurpose.Signature`, automática e sujeita ao teto do PR-80): só domínios dos destinatários,
  assunto truncado em 200 caracteres e nomes das assinaturas vão ao provedor; consentimento por conta pedido na tela.
  Falha ou resposta desconhecida mantêm a assinatura padrão.
- Redação: chip Compose acima do corpo mostra a assinatura atual, permite trocar na hora e pedir sugestão. A assinatura
  resolvida continua indo no `signatureView` que já alimenta o `MessageBuilder`; o cabeçalho `K9-Identity` recebe a
  assinatura escolhida. Rascunho com assinatura própria no cabeçalho não é sobrescrito.
- Limitações: a tela não edita a assinatura da identidade (o `Identity` continua sendo a origem da migração); a regra é
  só por domínio, não por contato; a sugestão por IA não guarda histórico. Testes em
  `:feature:mail:message:signature:api`, `:feature:mail:message:signature:internal` e `:feature:ai:internal`.

### Modo foco (PR-90)

Plano em [`docs/plans/90.md`](../plans/90.md). Flag `focus_mode` (desligada por padrão, ligada no debug).

- `feature/focus/api` (puro, com testes): `FocusDuration`, `FocusSchedule` (bloco que cruza a meia-noite pertence ao dia
  em que começou), `FocusPolicy` (VIP por endereço normalizado, sem `+tag`), `FocusController` (decide sempre contra o
  relógio, então o foco nunca dura além do prazo mesmo com o worker atrasado) e `FocusStore`. Estado único em JSON no
  `ConfigStore` com backend exclusivo `focus_mode` (`ai/internal/focus/FocusConfigStore.kt`).
- Ponto único no legado: `K9NotificationStrategy.shouldNotifyForMessage` consulta o gancho opcional
  `FocusNotificationGate` (legacy/core), depois de todos os filtros normais. `DefaultFocusNotificationGate`
  (legacy/ui) retém, registra no estado e pede à IA a urgência em segundo plano (`DefaultFocusUrgencyClassifier`,
  `AiPurpose.Focus`, automática, então respeita o teto do PR-80; só remetente, assunto e 200 caracteres; sem IA, chave,
  consentimento ou no teto, só VIP passa). Urgente: a notificação normal é criada depois. Ler/apagar a mensagem
  chega por `NotificationController.removeNewMailNotification` e tira a mensagem da contagem.
- Lembretes da agenda automática, tarefas, briefing e follow-up usam canais próprios e não passam pelo gate.
- Saída: `FocusExitNotifier` posta uma única notificação "Durante o foco: N e-mails (X importantes)" que abre a caixa
  de entrada. Quem dispara: `FocusEndWorker` (um trabalho no horário do fim, mais um periódico de 15 min para o fim
  da agenda), o botão de desligar e, preguiçosamente, o próprio gate.
- Acionamento: tile do Quick Settings (`FocusTileService`, toque liga com a última duração), botão no AssistAI
  (`FocusQuickButton`), item "Modo foco" em Configurações e tela completa (`FeatureLauncherTarget.FocusMode`) com
  duração, agenda, VIPs e sugestões (`CopilotMailbox.findFrequentCorrespondents`: remetentes da Caixa de entrada e
  destinatários dos Enviados, 30 dias).
- Indicadores: faixa abaixo da barra da lista (`FocusBanner`, nos dois layouts `message_list` e
  `split_message_list`) e linha no cabeçalho do widget do PR-85 (`MandaiWidgetFocusObserver` redesenha ao ligar/desligar).
- Não Perturbar: só leitura de `currentInterruptionFilter` (`DoNotDisturb.isOn`), sem permissão e sem alterar nada.
- Backup (PR-78): campo opcional `focus` (VIPs, agenda, última duração); sessão ativa e retidos nunca entram.
- Limitações: o menu lateral não ganhou botão (o acesso rápido é o AssistAI, o tile e Configurações); o fim de um bloco
  de agenda só some do widget no próximo redesenho; a faixa pode se sobrepor ao banner global de notificações.
  Testes novos em `:feature:focus:api` e `:feature:ai:internal`.

### Relatório semanal "Sua semana" (PR-91)

Plano em [`docs/plans/91.md`](../plans/91.md). Flag `weekly_report` (desligada por padrão, ligada no debug), item "Sua
semana" em Configurações e atalho no AssistAI.

- Cálculo local e puro em `feature/ai/api/report`: `WeeklyWindows` (segunda a domingo por dias locais),
  `WeeklyReportCalculator` (recebidos/enviados por conta e total, top 5 remetentes sem diferenciar caixa, recebidos por
  dia, tempo médio de resposta, comparação com a semana anterior) e `WeeklyReportSchedule` (próxima notificação).
- Dados: consulta só de leitura `WeeklyStatsOperations` (`legacy/storage`) sobre `messages`/`folders`/`threads`, exposta
  por `MessageStore.getWeeklyMessageRows` (com valor padrão vazio). Recebidas são datadas pela chegada
  (`internal_date`), enviadas pela `date`; lixeira, spam, rascunhos, saída, apagadas e placeholders ficam de fora. O
  tempo de resposta usa o pai direto na thread; sem pai recebido, a resposta não entra na média.
- Sem resposta: follow-ups vencidos (PR-69) sem `hasReplyTo`, em `LegacyWeeklyMailSource`.
- Tarefas ganharam `completedAtMillis` (campo aditivo no JSON); tarefas concluídas antes deste PR não contam como
  concluídas na semana. Assinaturas canceladas (PR-81), regras aplicadas e não desfeitas (PR-83) e o gasto de IA
  (PR-80, `AiUsageRepository.entries()`) vêm dos históricos que já existem.
- Tela em `feature/ai/internal/report` (MVI, gráfico `WeeklyBarChart` em `Canvas` com as cores do tema Bolt). O
  parágrafo de IA só é gerado ao tocar em "Gerar destaques", com `AiPurpose.Report` (automática: o teto do PR-80 em 100%
  bloqueia). Vão só números e endereços dos 5 maiores remetentes de contas com consentimento; nunca assunto nem corpo.
- Notificação: `WeeklyReportScheduler`/`WeeklyReportWorker` (`com.fsck.k9.ui.report`, nome único `weekly_report`),
  período de 7 dias, `setRequiresBatteryNotLow(true)`, padrão segunda às 8h, desligável na própria tela. Não renomeie o
  worker. Backend de configuração exclusivo `ai_weekly_report`; as configurações entram no backup do PR-78
  (`weeklyReport`, opcional em backups antigos).
- Limitações: a comparação com a semana anterior só aparece no total (não por conta); o nome da conta vem do perfil.
  O desempenho da consulta em caixas muito grandes só foi analisado, não medido.
- Testes novos em `:feature:ai:api`, `:feature:ai:internal`, `:feature:mail:message:autocalendar:internal` e
  `:legacy:storage` (`WeeklyStatsOperationsTest`, acrescentado ao `fork-test-tasks.txt`).

### Contatos com contexto (PR-92)

Plano em [`docs/plans/92.md`](../plans/92.md). Flag `contact_panel` (desligada por padrão, ligada no debug). Tocar no
avatar do remetente na leitura abre o painel "Contato"; com a flag desligada o avatar continua abrindo os detalhes.

- Cálculo local e puro em `feature/ai/api/contact`: `ContactStatsCalculator` (janela de 90 dias, último contato, tempo
  médio de resposta dos dois lados, conversas aguardando ele/eu) e a fonte `ContactMailSource`. `ContactLinks`
  (`feature/ai/internal/contact`) liga tarefas (PR-73) e compromissos da agenda automática ao contato pelo endereço
  inteiro, sem confundir `ana@x.com` com `banana@x.com`.
- Dados: consulta só de leitura `ContactStatsOperations` (`legacy/storage`), exposta por
  `MessageStore.getContactMessageRows` (padrão vazio). Recebidas por remetente, enviadas por Para/Cc/Cco; devolve
  assunto e a prévia de texto que o cliente já guardou (160 caracteres), nunca o corpo. Follow-ups vencidos (PR-69) de
  mensagens enviadas ao contato, em `LegacyContactMailSource`.
- Resumo de IA (`AiPurpose.Contact`, manual, conta no teto do PR-80): só ao tocar em "Resumir histórico" ou
  "Atualizar". Vão assuntos e trechos das 8 últimas conversas de contas com consentimento, no máximo 12.000
  caracteres; sem consentimento o painel oferece "Permitir e resumir". Cache por endereço no backend `ai_contact_summary`
  (50 contatos, texto em claro no aparelho, como o resto dos dados locais); falha não apaga o resumo anterior.
- Ações: escrever (mailto na conta da mensagem), buscar (Remetente/Para/Cc/Cco contém o endereço) e adicionar aos
  contatos (`ContactsContract.Intents.Insert`, sem permissão).
- VIP do modo foco (PR-90): linha "Modo foco" com botão marcar/remover, via `FocusStore`; só com a flag `focus_mode`
  ligada. Fora do PR: o avatar da lista (o toque ali alterna a seleção).
- Testes novos em `:feature:ai:api`, `:feature:ai:internal` e `:legacy:storage` (`ContactStatsOperationsTest`,
  acrescentado ao `fork-test-tasks.txt`).

### MandAI Web (W1 a W8)

Cliente de e-mail web com IA, na pasta `web/` (Node 22, TypeScript, Fastify, React/Vite, SQLite). Plano em
`docs/fork/plano-web.md`; instruções em `web/README.md`; segurança em `web/SECURITY.md`; migração para a VPS em
`docs/fork/web-vps.md`. Não interfere no app Android: tem workflow próprio (`.github/workflows/fork-web.yml`, só roda
quando `web/` muda).

- W1 plano, W2 base (login, SQLite, Docker, CI com GreenMail), W3 contas IMAP/SMTP, W4 leitura segura, W5 escrita,
  W6 IA (OpenRouter), W7 revisão de segurança (limites persistidos, auditoria, rotação da chave, CSP, Dependabot).
- W8: `.devcontainer/devcontainer.json` (Codespaces, porta 8080), `web/scripts/codespaces-start.sh` (gera segredo e
  senha de teste em `web/.codespaces.env`, ignorado pelo git), `web/scripts/backup.sh` e `restore.sh` (usam o CLI
  `server/src/cli/backup.ts`, API de backup online do `better-sqlite3`, com teste em `server/test/backup.test.ts`),
  o guia da VPS e, no CI, validação do devcontainer (jq), `shellcheck` dos scripts e o artefato da imagem Docker
  (`mandai-web-image-<número>`, 7 dias, só em push no `develop`).
- Rodar os testes: `cd web && npm ci && npm run typecheck && npm run lint && npm test`. Os testes `greenmail-*`
  precisam do GreenMail (IMAP 3143, SMTP 3025) e das variáveis `GREENMAIL_HOST`, `GREENMAIL_IMAP_PORT`,
  `GREENMAIL_SMTP_PORT`; os usuários e opções estão no serviço `greenmail` do workflow. Sem Docker, use o jar
  standalone do GreenMail 2.1.3 com as mesmas opções. As telas: `npx playwright test` (prints no artefato do CI).
- Documentos em `docs/fork/` passam pelo flexmark do spotless: use títulos e listas, linha final única, sem tabelas
  que precisem de realinhamento.
- Pendências do usuário: testar no Codespaces com contas reais (senhas de app) e uma chave real da OpenRouter;
  decidir domínio e VPS (plano-web.md, seção 6); fazer a primeira instalação seguindo `web-vps.md` e o teste de
  restauração do backup. Build da imagem, Caddy com domínio e o cron de backup só foram verificados pelo CI (build e
  teste de fumaça); o resto nunca rodou numa VPS.

### Testes de ponta a ponta (PR-79)

Workflow `Fork - E2E tests` (`.github/workflows/fork-e2e.yml`). Roda em `pull_request` para `develop` e em
`workflow_dispatch`, com `continue-on-error: true` até estabilizar.

- Emulador API 34 x86_64 pelo `reactivecircus/android-emulator-runner` (tag v2.38.0 fixada por SHA), com cache de AVD
  e KVM.
- GreenMail 2.1.3 como serviço (IMAP 3143, SMTP 3025) e um servidor HTTP falso em `http://10.0.2.2:8099` para a IA.
  Sem segredo real: usuários, senhas e chave são valores de teste.
- `MandAiE2eTest` (`app-thunderbird/src/androidTest`) cria a conta pelo `AccountCreator` real (IMAP/SMTP contra o
  GreenMail) e cobre caixa de entrada, leitura, resposta e envio, resumo com a IA falsa e Configurações > Diagnóstico.
- Relatório e screenshots de falha ficam no artifact `mandai-e2e-<número>` (7 dias). Duração esperada: 25 a 50 min.
- Localmente não roda: a VPS não tem Android SDK. Rodar só no CI.
- Limitação: o assistente de conta não é percorrido tela a tela; a criação usa o mesmo caso de uso que ele, e as
  telas de conta continuam cobertas pelos testes de tela do PR-43.

## 4. Armadilhas já encontradas

Cada item abaixo custou pelo menos uma rodada de build ou de teste do usuário.

1. **Um arquivo de `ConfigStore` por `backend`.** `DataStoreConfigBackendFactory` nomeia o arquivo só pelo campo
   `backend` do `ConfigId`, mas cria um `DataStore` por `ConfigId`. Dois stores com o mesmo `backend` e `feature`
   diferente abrem o mesmo arquivo duas vezes e derrubam o app. Todo store novo usa um `backend` exclusivo
   (`ai`, `ai_consent`, …).
2. **Falha inesperada não pode derrubar tela do app original.** ViewModels que rodam dentro de telas legadas usam um
   `CoroutineExceptionHandler` que transforma a exceção em `AiError.Unknown` e guarda só o nome da classe da exceção
   em `errorDetail`, mostrado entre parênteses. Veja `AiSummaryViewModel` e `AiComposeViewModel`.
3. **Memória do Gradle no CI.** A configuração herdada pede 10 GB; os runners de repositório privado têm menos e o
   job era encerrado. O passo "Fit Gradle memory to the runner" do workflow resolve; não o remova.
4. **Módulo com Compose usa `ThunderbirdPlugins.Library.androidCompose`.** O plugin `Library.android` simples não traz
   Compose, serialização, o design system nem os auxiliares de teste.
5. **Design system é o Bolt**, em `components/ui/bolt`, pacote `net.thunderbird.components.ui.bolt`. Não há
   `LinearProgressIndicator`, chips clicáveis, parâmetro `minLines` nem ícone de IA. Ícones disponíveis:
   `Icons.Outlined.*` (lista em `atom/icon/Icons.kt`). Material 3 puro não é permitido fora do design system.
6. **Teste de módulo Koin.** `FeatureAiModuleKtTest` usa `verify`; todo tipo externo que um construtor recebe entra em
   `extraTypes`. Registre ViewModels pelo tipo concreto (`viewModel { MeuViewModel(...) }`).
7. **Kotlin.** `Nothing` não pode ser tipo reificado: contratos sem efeitos declaram `sealed interface Effect` vazio.
   `explicitNulls` do `Json` é experimental e não compila sem opt-in.
8. **Logger.** O correto é `net.thunderbird.components.core.logging.Logger`, apesar do que diz o `AGENTS.md`. Nunca
   registre conteúdo de e-mail, endereços ou a chave.
9. **Textos.** Inglês em `res/values/strings.xml` e português em `res/values-pt-rBR/strings.xml` do próprio módulo.
   Não edite os `strings.xml` do código original.
10. **Flags.** Ao mudar o catálogo, incremente o campo `version`. Para a funcionalidade aparecer no APK de teste,
    ligue a flag em `overrides.thunderbird.debug`; o `default` continua `false`.
11. **Workers do WorkManager** só são criados pelo `K9WorkerFactory` se a classe estiver no pacote `com.fsck.k9` ou
    `net.thunderbird.app.common`. Registre o worker com `factory { (parameters: WorkerParameters) -> ... }` e acrescente
    `definition<...>(WorkerParameters::class)` nos dois `DependencyInjectionTest`. Não renomeie um worker já
    publicado: o trabalho agendado guarda o nome da classe.
12. **Branches empilhadas.** Depois que a branch-base é integrada com squash, trazer `develop` para a branch seguinte
    gera conflitos de "adicionado nos dois lados". Resolva arquivo por arquivo e confira que não sobraram marcadores
    antes de `git add`. Prefira não empilhar: espere o merge e parta de `origin/develop`.
13. **Tradução automática do navegador** quebra formulários do GitHub. Se o usuário não conseguir salvar algo nas
    configurações do repositório, peça para desligar a tradução da página.
14. **Privacidade.** Mensagens cifradas ou assinadas (`cryptoResultAnnotation != null`) nunca vão ao provedor. Conteúdo
    de e-mail só é enviado depois do consentimento da conta (`AiConsentRepository`). Texto digitado pelo próprio
    usuário não exige consentimento. As instruções ao modelo mandam ignorar instruções contidas no e-mail.

## 5. Padrões a reutilizar

- **Expor uma tela nova ao código legado:** interface com `@Composable Content(...)` em `feature/ai/api`,
  implementação e `single<...>` em `feature/ai/internal`, e no legado um `ComposeView` com
  `themeProvider.WithTheme { koinInject<Interface>().Content(...) }`. Exemplos: `AiMessageSummary`,
  `AiComposeAssistant`.
- **Abrir um painel a partir de uma Activity Java:** fragmento Kotlin pequeno que hospeda o `ComposeView` e devolve o
  resultado com `setFragmentResult`. Exemplo: `AiComposeFragment`.
- **Tela Compose com rota própria:** `Route` + `Navigation` na api, registro em `FeatureLauncherTarget` e
  `FeatureLauncherNavHost`. Exemplo: `AiSettingsRoute`.
- **MVI:** `Contract` (State, Event, Effect, `abstract class ViewModel`), ViewModel que estende a classe abstrata, UI
  com `viewModel.observe { efeito -> }`. Testes com `MainDispatcherHelper(UnconfinedTestDispatcher())` e fakes; os
  fakes compartilhados estão em `feature/ai/internal/src/test/.../Fakes.kt`.
- **Chamar a IA:** injete `AiTextGenerator`. Ele já confere flag, ativação e configuração e devolve
  `Failed(NotConfigured)` quando algo falta.

## 6. Próximos PRs

Ordem recomendada: PR-05, PR-10, PR-06, PR-07, PR-08, PR-09 e depois a central Copiloto (PR-11 a PR-16). Cada PR
segue o ciclo da seção 2 e as regras da seção 4. Antes de escrever, leia os arquivos citados; os números de linha
mudam.

### PR-05 · `feat/05-ai-refine` · Refinar o texto gerado

Objetivo: na tela de resultado do painel "Escrever com IA", permitir ajustar o rascunho sem redigitar o pedido.

- Ações: **Refazer**, **Traduzir** (com escolha de idioma), **Alongar**, **Encurtar**, tom **Formal** e **Casual**.
- Onde: `feature/ai/internal/.../compose/`. Não toca no código legado.
- `AiComposeContract`: novo `enum class Refinement`, evento `OnRefineClick(refinement)`, evento para o idioma da
  tradução, e no estado uma lista com as versões anteriores do rascunho para o botão **Desfazer**.
- `AiComposeViewModel`: refinar é uma nova chamada a `textGenerator.generate` em que o conteúdo é o rascunho atual e
  a instrução diz o que mudar e manda devolver só o texto. **Refazer** repete o último pedido. Durante a geração os
  botões ficam desativados. O rascunho é texto do próprio usuário e do modelo, então refinar não exige novo
  consentimento.
- UI em `DefaultAiComposeAssistant.kt`: os botões cabem mal em uma linha; use linhas com `ButtonOutlined` ou um
  `FlowRow`. Idiomas da tradução: lista curta fixa (português, inglês, espanhol) em um diálogo simples.
- Textos novos em inglês e português. Nenhuma flag nova: usa `ai_compose`.
- Testes: cada refinamento envia o rascunho atual; desfazer volta à versão anterior; falha vira erro e mantém o
  rascunho anterior.
- Teste manual: gerar um texto, aplicar cada ação, desfazer, inserir.

### PR-10 · `feat/10-noreply-warning` · Aviso ao responder para "no-reply"

Objetivo: avisar antes do envio quando algum destinatário parece ser uma caixa que ninguém lê.

- Sem IA. Flag nova `noreply_warning`, ligada no debug.
- Detecção em função pura e testável: parte local do endereço igual a ou começando por `no-reply`, `noreply`,
  `no_reply`, `donotreply`, `do-not-reply`, `nao-responda`, `naoresponda`, sem diferenciar maiúsculas.
- Onde colocar: módulo novo pequeno (`feature/mail/message/composer` já existe com `api`/`internal`; avalie pôr a
  função lá) e o aviso em `MessageCompose.java`, no caminho de `checkToSendMessage()`, antes do envio.
- Aviso: diálogo com "Enviar mesmo assim" e "Cancelar". Veja como `MessageCompose.java` mostra o diálogo de pasta de
  enviados inexistente (`SentFolderNotFoundConfirmationDialogFragmentFactory`) e siga o mesmo padrão.
- Testes: tabela de endereços que devem e não devem disparar o aviso.
- Teste manual: responder a um e-mail de `no-reply@...` e tocar em enviar; enviar para endereço comum sem aviso.

### PR-06 · `feat/06-pin` · Fixar mensagens

Objetivo: marcar mensagens para ficarem no topo da pasta.

- Flag `message_pin` (já existe). Armazenamento local próprio; não altere tabelas do banco de mensagens.
- Comece pesquisando: como a lista é montada e ordenada (`legacy/ui/legacy/.../messagelist/`,
  `feature/mail/message/list`, `MessageListRepository`, `MessageListLoader`) e qual identificador estável de mensagem
  usar (`MessageReference.toIdentityString()`).
- Entrega mínima: ação "Fixar/Desafixar" na leitura e na lista, e as fixadas no topo da lista da pasta.
- Risco principal: a ordenação é feita em SQL no código legado. Se reordenar a lista exigir mexer fundo nisso, reduza
  o escopo para uma seção "Fixadas" acima da lista e registre a limitação no PR.
- Limitação conhecida: não sincroniza entre aparelhos nesta versão.

### PR-07 · `feat/07-snooze` · Adiar mensagens

- Flag `message_snooze`. Opções: mais tarde hoje, amanhã 9h, esta semana, próxima semana, escolher data.
- A mensagem sai da lista da caixa de entrada e volta no horário, com notificação. Pasta virtual "Adiados".
- Agendamento com WorkManager, que o projeto já usa (`legacy/core/.../job/`). Reagendar após reinício do aparelho.
- Armazenamento local próprio. Limitação: no webmail a mensagem continua na caixa de entrada.
- É o maior PR da fase. Considere dividir em dois: (a) armazenar e esconder/mostrar, (b) notificação e pasta virtual.

### PR-08 · `feat/08-send-later` · Envio agendado

- Flag `send_later`. Botão ao lado de enviar, com as mesmas opções de horário do PR-07.
- Pesquise como a Caixa de saída e o envio funcionam (`MessagingController`, `OutboxFolderManager`) antes de desenhar.
- A mensagem fica na Caixa de saída com o horário; pode ser cancelada ou editada. O envio parte do aparelho, que
  precisa estar ligado e com rede; diga isso na tela.

### PR-09 · `feat/09-undo-send` · Desfazer envio

- Flag `undo_send`. Depende do PR-08: é um envio agendado de 5, 10 ou 30 segundos com um aviso "Desfazer" que reabre
  o rascunho.

### PR-11 a PR-16 · Central Copiloto

Descritos no plano. Recomendações antes de começar:

- A referência é a tela "Copiloto" do aplicativo Canary Mail: uma saudação, quatro atalhos ("Leia novos e-mails
  importantes", "Enviar respostas pendentes", "Cancelar assinatura de boletins", "Veja quem leu seus e-mails") e um
  campo "Pergunte-me qualquer coisa". As capturas originais não estão no repositório; peça-as ao usuário se precisar.
- PR-11 cria só a tela e a navegação, atrás da flag `copilot_hub`. Descubra primeiro onde encaixar a entrada (o app
  não tem barra inferior de abas; o menu lateral é o candidato).
- PR-15 mostra apenas confirmações de leitura consentidas (MDN). Rastreamento por imagem invisível está vetado.
- PR-14 reutiliza `ListUnsubscribeHelper.kt` e só cancela automaticamente pelo método de um clique.

### Itens menores em aberto

- Resumo da conversa inteira, e não só da mensagem aberta: exige carregar o corpo das outras mensagens, o que não tem
  caminho simples (`MessageListRepository.getThread` só devolve prévias de 512 caracteres).
- Cache do resumo em disco e botões de avaliação.
- Ícone próprio de IA (hoje é `ic_bolt`); pode ser um `ImageVector` desenhado no módulo, como
  `feature/notification/api/.../ui/icon/atom/NewEmail.kt`.
- Troca de nome, ícone e identificador do pacote antes de distribuir o APK além de teste pessoal.
- Um job de CI com `detekt` e `spotlessCheck` só para os módulos próprios, se a cota de minutos permitir.
- Sincronização periódica com o projeto original (`main → develop`). Confirme antes se o repositório é um fork de
  verdade para o GitHub; se não for, a sincronização é feita por `git fetch` do repositório original.

