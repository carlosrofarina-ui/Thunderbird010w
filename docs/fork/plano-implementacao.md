# Plano de implementação — funcionalidades estilo "Copiloto"

Plano para adicionar a este fork do Thunderbird para Android as funcionalidades vistas nas capturas de tela de
referência (assistente de IA, resumo, redação, adiar, fixar, envio agendado etc.), em pull requests pequenos,
testáveis via GitHub Actions e reversíveis.

Base analisada: branch `main` no commit `76e65d5` (11/11/2026).

Situação em 12/11/2026: PR-00 a PR-04 integrados na `develop`. O andamento, as armadilhas encontradas e a
especificação detalhada dos próximos PRs estão em [`guia-de-continuacao.md`](guia-de-continuacao.md).

## 1. Situação atual do repositório

O que foi verificado no código antes de planejar:

|                 Item                  |                                                              Situação hoje                                                              |
|---------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------|
| Branch padrão do fork                 | `2.8-MAINT` (código do K-9 Mail de 2010). **Precisa ser trocada**, ver PR-00.                                                           |
| Feature flags                         | Existem. Catálogo em `config/featureflag/thunderbird_mobile_featureflag.catalog.json`; em builds debug dá para ligar/desligar pelo app. |
| Tela de redação                       | Legada (`legacy/ui/legacy/.../activity/MessageCompose.java`), com módulo novo em `feature/mail/message/composer`.                       |
| Leitura de mensagem                   | Legada (`MessageViewFragment.kt`, `MessageTopView.kt`), com módulo novo em `feature/mail/message/reader`.                               |
| Lista de mensagens                    | Legada (`MessageListFragment.kt`), com módulo novo em `feature/mail/message/list`.                                                      |
| Cancelar inscrição (List-Unsubscribe) | Já existe para uma mensagem (`ListUnsubscribeHelper.kt`). Falta a versão em lote.                                                       |
| Confirmação de leitura                | Já existe o pedido de confirmação (MDN) nas configurações de envio da conta. Falta o painel "quem leu".                                 |
| Adiar, fixar, envio agendado          | Não existem. Nenhuma ocorrência no código.                                                                                              |
| IA / LLM                              | Não existe. Nenhuma dependência de IA no projeto.                                                                                       |
| WorkManager                           | Já usado (`legacy/core/.../job/`). Serve de base para adiar e envio agendado.                                                           |
| Cliente HTTP                          | OkHttp já é dependência (autodiscovery). Serve para chamar a API de IA sem biblioteca nova.                                             |
| CI                                    | `build-android.yml` compila em todo PR, mas **não publica o APK**. Falta um workflow que gere o APK para teste.                         |

## 2. Regras do projeto que o plano respeita

Vêm de `AGENTS.md` e das ADRs em `docs/engineering/adr/`:

- Código novo em Kotlin, UI nova em Jetpack Compose com os componentes do design system, padrão MVI, injeção com Koin.
- Cada funcionalidade em módulo `feature:*` dividido em `:api` e `:internal` (ADR-0009). Só `app-common` e os módulos
  `app-*` enxergam `:internal`.
- Evitar lógica nova em `legacy:*`. Nas telas legadas entra apenas o ponto de chamada (um botão que abre a tela nova).
- Testes com fakes, `assertk`, Turbine; nome do objeto testado `testSubject`.
- Nunca registrar em log conteúdo de e-mail, endereços ou chaves.

## 3. Como cada mudança fica reversível

Três camadas, da mais rápida para a mais definitiva:

1. **Feature flag.** Toda funcionalidade nasce atrás de uma flag com `"default": false` no catálogo. Em build debug,
   liga-se pela tela de depuração do app. Desligar a flag esconde a funcionalidade sem novo build.
2. **Revert do PR.** Cada PR é integrado com *squash merge*, então vira um único commit. `git revert <commit>` desfaz a
   funcionalidade inteira. Para isso valer, cada PR toca só os arquivos da sua funcionalidade.
3. **Dados isolados.** O banco de mensagens não aceita downgrade. Por isso nenhuma funcionalidade deste plano altera
   tabelas existentes: dados novos (adiados, fixados, agendados, cache de resumos) ficam em armazenamento próprio do
   módulo. Reverter o código deixa no máximo um arquivo órfão, nunca um banco incompatível.

Exceção conhecida: mensagens já enviadas, inscrições já canceladas e textos já enviados ao provedor de IA não podem
ser desfeitos por nenhuma dessas camadas.

## 4. Fluxo de branches e pull requests

```text
upstream (thunderbird/thunderbird-android)
        │  "Sync fork" semanal
        ▼
      main  ───────────────►  espelho do upstream, sem commits próprios
        │  PR de sincronização
        ▼
     develop  ─────────────►  branch padrão do fork; recebe as funcionalidades
        ▲
        │  PR com squash merge
  feat/NN-nome             ►  uma branch por funcionalidade
```

- `main` continua igual ao upstream para que a sincronização nunca dê conflito.
- `develop` é onde o fork diverge. Atualizações do upstream entram por um PR `main → develop`.
- Nome da branch: `feat/NN-nome-curto`, com `NN` igual ao número do PR neste plano.
- Título do PR em Conventional Commits, por exemplo `feat(ai): add conversation summary`.
- Cada PR tem uma issue correspondente e usa `.github/pull_request_template.md`, preenchendo: descrição, capturas de
  tela, como testar, flag que controla, como reverter.

### Critério de aceite comum a todos os PRs

- CI verde: o APK do Thunderbird compila e passam os testes unitários listados em `.github/fork-test-tasks.txt`. Cada
  PR acrescenta a essa lista os testes dos módulos que cria.
- `detekt`, `spotlessCheck` e lint não rodam no CI do fork; quando não puderem ser executados antes do PR, isso é dito
  na descrição.
- APK debug publicado como artefato do workflow e testado no aparelho.
- Com a flag desligada, o app se comporta exatamente como antes do PR.
- Roteiro de teste manual escrito no PR, com o resultado esperado de cada passo.

## 5. Fase 0 — Preparação

### PR-00 · `chore/00-fork-setup` · Preparar o fork

- Criar `develop` a partir de `main`.
- Workflow novo `.github/workflows/fork-build-apk.yml`: roda em PR para `develop`, em cada merge na `develop` e
  manualmente (`workflow_dispatch`); executa `./gradlew :app-thunderbird:assembleFullDebug -Pminify=false` e publica
  o APK como artefato por 14 dias.
- Assinatura estável: o workflow restaura um keystore de depuração fixo a partir do secret
  `FORK_DEBUG_KEYSTORE_BASE64`. Sem o secret o APK ainda é gerado, mas cada build sai com chave diferente e o Android
  recusa instalar por cima da versão anterior.
- O build debug usa o sufixo `.debug` no identificador, então instala ao lado do Thunderbird oficial sem substituí-lo.
- O repositório é privado, e o Actions tem cota mensal de minutos nesse caso. Para não gastá-la, os workflows herdados
  do upstream (compilação do K-9 Mail e do catálogo de UI, verificações de qualidade, segurança, triagem de issues e
  de PRs) recebem a condição `github.repository == 'thunderbird/thunderbird-android'` e deixam de rodar aqui. Os
  arquivos continuam no repositório para que a sincronização com o upstream não gere conflito.
- `.github/dependabot.yml` é removido, para o Dependabot não abrir PRs de atualização de dependências no fork.
- Consequência: no fork, o CI garante que o Thunderbird compila e roda apenas os testes unitários listados em
  `.github/fork-test-tasks.txt`. `detekt`, `spotless` e lint não rodam automaticamente.
- Reversão: `git revert` do commit de squash restaura os workflows originais e apaga o novo.

Passos manuais no GitHub, que só o dono do repositório consegue fazer:

1. Settings → General → Default branch: trocar `2.8-MAINT` por `develop`.
2. Settings → Secrets and variables → Actions: cadastrar o secret `FORK_DEBUG_KEYSTORE_BASE64`.

### PR-01 · `feat/01-ai-module-skeleton` · Esqueleto dos módulos e flags

- Módulos `feature:ai:api` e `feature:ai:internal`, registrados em `settings.gradle.kts` e ligados em `app-common`.
- `AiFeatureAvailability`: ponto único que as telas consultam para saber se o assistente e cada funcionalidade de IA
  estão disponíveis. Uma funcionalidade de IA só fica disponível se a flag `ai_assistant` também estiver ligada.
- Flags no catálogo, todas com `"default": false`: `ai_assistant`, `ai_summarize`, `ai_compose`, `message_snooze`,
  `message_pin`, `send_later`, `undo_send`, `copilot_hub`.
- O workflow do fork passa a rodar os testes unitários listados em `.github/fork-test-tasks.txt`.
- Nenhuma mudança visível no app, além das flags novas na tela de depuração.
- Tamanho: pequeno.

## 6. Fase 1 — Núcleo de IA

### PR-02 · `feat/02-ai-provider` · Provedor de IA e configurações

- `feature:ai:api`: interface `AiTextGenerator` (entrada: instrução + texto; saída: `Flow` com os trechos de texto à
  medida que chegam, terminando em sucesso ou erro tipado). Nenhuma tela conhece o provedor concreto.
- `feature:ai:internal`: cliente HTTPS com OkHttp no formato da API de *chat completions* da OpenAI, com resposta em
  streaming. Pré-configurado para o OpenRouter (`https://openrouter.ai/api/v1`, modelo `openrouter/auto`); endereço,
  chave e nome do modelo são editáveis, então qualquer serviço compatível com esse formato funciona.
- Só aceita endereço `https://`. `http://` é aceito apenas para um provedor rodando no próprio aparelho.
- Tela "Assistente de IA" em Configurações → Configurações gerais: aviso de privacidade, ligar/desligar, endereço,
  modelo, chave, botões "Salvar" e "Testar conexão".
- Chave cifrada com AES-GCM por uma chave do Android Keystore antes de ir para o disco; fica fora da exportação de
  configurações e nunca vai para o log.
- Nada é enviado ao provedor se a flag `ai_assistant` estiver desligada, se o usuário não tiver ativado o assistente
  ou se a configuração estiver incompleta.
- A flag `ai_assistant` passa a vir ligada nos builds **debug** do Thunderbird, para a tela aparecer no APK de teste.
- O consentimento por conta fica para o PR-03, que é o primeiro a enviar conteúdo de e-mail.
- Flag: `ai_assistant`. Tamanho: médio.

### PR-03 · `feat/03-ai-summarize` · Resumir com IA

- Botão "Resumir com IA" entre o cabeçalho e o corpo da mensagem aberta. Ao tocar, mostra o cartão "Resumo" em
  tópicos, com o texto chegando aos poucos; o cartão pode ser fechado e a geração refeita em caso de erro.
- Consentimento por conta na primeira vez: explica que o texto das mensagens daquela conta sai do aparelho e vai para
  o provedor configurado. Sem aceite, nada é enviado.
- Entrada: assunto e texto da mensagem aberta, limitado a 24 mil caracteres. As outras mensagens da conversa ficam
  para um PR posterior: o app não tem um caminho simples para carregar o corpo delas.
- Mensagens cifradas ou assinadas não oferecem resumo, para o conteúdo delas nunca ir ao provedor.
- O pedido instrui o modelo a ignorar instruções contidas no próprio e-mail.
- O resumo fica em memória enquanto a mensagem está aberta; não é gravado em disco. Cache em disco e botões de
  avaliação ficam para depois.
- Ponto de contato com o legado: um `ComposeView` em `message.xml` e uma função em `MessageViewFragment.kt`.
- A flag `ai_summarize` passa a vir ligada nos builds debug do Thunderbird.
- Flag: `ai_summarize`. Tamanho: médio.

### PR-04 · `feat/04-ai-compose` · Escrever com IA

- Botão na barra da tela de redação abre o painel "Escrever com IA": campo "O que a mensagem deve dizer?" e, em
  respostas, os atalhos **Positiva**, **Negativa** e **Adiar**.
- Tela de resultado com **Editar pedido** e **Inserir**. Inserir coloca o texto no topo do corpo, acima da assinatura
  e da citação, sem apagar o que já estava digitado.
- O pedido leva a data e a hora do celular: o texto abre com a saudação do período (Bom dia de 5h a 11h59, Boa tarde
  de 12h a 17h59, Boa noite de 18h a 4h59) e as datas citadas ("amanhã", "sexta") batem com o dia real.
- Em respostas, a mensagem original entra como contexto e a resposta sai no idioma dela. O consentimento por conta é
  o mesmo do resumo; em mensagem nova só o pedido digitado é enviado e não há pergunta.
- Mensagens originais cifradas ou assinadas não são enviadas ao provedor.
- Pontos de contato com o legado: um item de menu, quatro trechos em `MessageCompose.java` e o fragmento
  `AiComposeFragment.kt`, que hospeda o painel.
- A flag `ai_compose` passa a vir ligada nos builds debug do Thunderbird.
- Os APKs do workflow passam a ficar guardados por 2 dias, em vez de 14, por causa da cota de armazenamento.
- Flag: `ai_compose`. Tamanho: médio.

### PR-05 · `feat/05-ai-refine` · Refinar o texto

- Com um rascunho pronto no painel "Escrever com IA", botões **Refazer**, **Traduzir** (português, inglês ou
  espanhol), **Alongar**, **Encurtar**, **Formal** e **Casual**, mais **Desfazer última mudança**.
- Refazer repete o último pedido; as outras ações reescrevem o rascunho atual com a mudança pedida.
- Se uma ação falhar, o rascunho anterior volta. "Editar pedido" descarta o histórico.
- Não pede novo consentimento: o que vai ao provedor é o rascunho, não o e-mail original (exceto em Refazer, que repete
  o pedido já consentido).
- Flag: `ai_compose` (mesma do PR-04). Tamanho: pequeno.

## 7. Fase 2 — Organização da caixa de entrada

### PR-06 · `feat/06-pin` · Fixar mensagens

- "Fixar no topo" / "Desafixar" no menu da leitura de mensagem e no menu de seleção da lista (toque longo).
- Mensagens fixadas aparecem no topo da lista da pasta, com 📌 antes do assunto; dentro dos dois grupos vale a ordem
  escolhida pelo usuário.
- Armazenamento próprio em `feature/mail/message/pin` (`PinnedMessageStore`, `ConfigStore` com backend
  `message_pin`), pela chave `MessageReference.toIdentityString()`. Nenhuma tabela do banco muda.
- A reordenação é feita em `MessageListLoader`, depois da ordenação existente; vale para as duas implementações da lista.
- Limitações: não sincroniza entre aparelhos; mover a mensagem de pasta desfaz o alfinete; na lista agrupada por
  conversa, o alfinete fica na mensagem mais recente da conversa.
- Flag: `message_pin`, ligada no debug. Tamanho: médio.

### PR-07 · `feat/07-snooze` · Adiar mensagens

- "Adiar" no menu da leitura de mensagem e no menu de seleção da lista. Opções: mais tarde hoje (3 horas depois,
  oferecida até as 18h), amanhã às 9h, sábado às 9h, próxima semana (segunda às 9h) e escolher data e hora.
- A mensagem some de todas as listas até a hora marcada. O filtro olha a hora gravada, então ela reaparece mesmo se o
  agendamento falhar.
- Na hora marcada, o WorkManager (`SnoozeWorker`) apaga o adiamento, recarrega a lista e mostra uma notificação que
  abre a mensagem, no canal de mensagens da conta.
- Armazenamento em `feature/mail/message/snooze` (`SnoozedMessageStore`, backend `message_snooze`); cálculo dos
  horários em `SnoozeOption`. Tela e agendamento em `legacy/ui/legacy/.../ui/snooze/`.
- Limitações desta versão: não há pasta "Adiados" para ver ou cancelar antes da hora; widgets e contagens de não lidas
  ainda contam a mensagem; adiamento só neste aparelho; na lista agrupada por conversa vale o mesmo que no PR-06.
- Flag: `message_snooze`, ligada no debug. Tamanho: grande.

### PR-08 · `feat/08-send-later` · Envio agendado

- "Enviar mais tarde" no menu da tela de redação, com as mesmas opções de horário do adiamento (seletor
  `ScheduleTimeDialog`, extraído do PR-07). Todas as verificações do envio normal continuam valendo.
- A mensagem vai para a Caixa de saída na hora, como num envio comum, mas fica retida: o laço de envio de
  `MessagingController` pula as mensagens agendadas (`isSendScheduledForLater`). Qualquer falha ao ler o agendamento
  resulta em enviar agora, então nada fica preso por engano.
- A chave é a conta + o cabeçalho `Message-ID`, que não muda entre a montagem e o envio. A retenção é gravada antes de
  a mensagem entrar na Caixa de saída.
- Na hora marcada, `SendLaterWorker` libera a mensagem e dispara o envio. Se o aparelho estiver sem rede, ela sai na
  próxima sincronização.
- Para cancelar ou editar: abrir a mensagem na Caixa de saída e usar "Mover para rascunhos".
- Limitação: a data do e-mail é a da hora em que foi escrito, não a do envio.
- Armazenamento em `feature/mail/message/sendlater` (`ScheduledSendStore`, backend `send_later`).
- Flag: `send_later`, ligada no debug. Tamanho: grande.

### PR-09 · `feat/09-undo-send` · Desfazer envio

- Ao tocar em enviar, a tela de redação mostra "Enviando… **Desfazer**" por 10 segundos antes de entregar a mensagem.
  Nada é gravado nem enviado nesse intervalo.
- **Desfazer** cancela e mantém a mensagem aberta, como estava. Sair da tela durante a contagem envia na hora, para a
  mensagem nunca se perder.
- Não se aplica ao "Enviar mais tarde", que já pode ser cancelado pela Caixa de saída.
- Diferente do plano original, não reaproveita a retenção do PR-08: segurar o envio na própria tela é mais simples e
  dispensa mover a mensagem de volta para rascunhos.
- Flag: `undo_send`, ligada no debug. Tamanho: pequeno.

### PR-10 · `feat/10-noreply-warning` · Aviso ao responder para "no-reply"

- Ao tocar em enviar, se algum destinatário (Para, Cc ou Cco) parecer uma caixa automática, o app mostra "Ninguém lê
  este endereço" com **Enviar mesmo assim** e **Cancelar**. O aviso aparece uma vez por mensagem.
- Detecção em `NoReplyAddress` (`feature/mail/message/composer/api`), sem IA: a parte antes do `@`, ignorando
  maiúsculas e os separadores `-`, `_` e `.`, começa com `noreply`, `donotreply`, `naoresponda` ou `naoresponder`.
- Ponto de contato com o legado: `checkToSendMessage()` em `MessageCompose.java`.
- Flag nova `noreply_warning`, ligada no debug. Tamanho: pequeno.

## 8. Fase 3 — Central "Copiloto"

### PR-11 · `feat/11-copilot-hub` · Central Copiloto

- Item **Copiloto** no menu ⋮ da lista de mensagens (as duas implementações da lista). Preferido ao menu lateral, que
  exigiria mexer em 8 arquivos do módulo de navegação.
- Tela em `feature/ai/internal/.../copilot/` (rota `CopilotRoute`): saudação, os quatro atalhos e o campo
  "Pergunte-me qualquer coisa". Nesta etapa os atalhos e o campo aparecem como "Em breve"; cada PR seguinte liga um
  deles mudando `CopilotShortcut.isAvailable` e tratando o clique em `DefaultCopilotNavigation`.
- Flag: `copilot_hub`, ligada no debug. Tamanho: pequeno.

### PR-12 + PR-13 · `feat/12-copilot-mail` · E-mails importantes e respostas pendentes

- Os dois atalhos foram feitos juntos porque usam a mesma busca.
- `CopilotMailbox` (`feature/ai/api`) é implementado no app (`LegacyCopilotMailbox`): lê a Caixa de entrada dos últimos
  30 dias de todas as contas, até 300 mensagens por conta, só dados locais.
- Regras em `CopilotRanking`, sem IA e testadas:
  - **Importantes:** não lidas, de pessoas (sem `no-reply` e sem as próprias), com estrela e endereçadas
    diretamente a você primeiro.
  - **Pendentes:** lidas, não respondidas, endereçadas diretamente a você (no Para) nos últimos 14 dias.
- Tocar abre a mensagem; nas pendentes, **Responder** abre a resposta (onde o "Escrever com IA" está disponível).
- Resumo de uma linha por IA ficou de fora, para não gastar chamadas a cada abertura.

### PR-14 + PR-15 · `feat/14-copilot-unsubscribe-receipts` · Boletins e confirmações de leitura

- **Cancelar assinatura de boletins:** agrupa os remetentes da Caixa de entrada dos últimos 30 dias com 2 ou mais
  mensagens, verifica nos 40 mais frequentes a mensagem mais recente e mostra os que têm `List-Unsubscribe`.
  "Cancelar assinatura" abre um e-mail pronto (`mailto:`) ou a página do remetente, como o menu da leitura já fazia.
  Nada é enviado nem aberto sem o toque do usuário.
- **Ver quem leu seus e-mails:** lista as confirmações de leitura (MDN) recebidas, reconhecidas pelo assunto ("Read:",
  "Lida:", "Confirmação de leitura" etc.). Limitação: confirmações com outro assunto não aparecem. Rastreamento por
  imagem invisível continua vetado.
- Regras em `CopilotRanking` (`frequentSenders`, `isReadReceiptSubject`), testadas.

### PR-16 · `feat/16-copilot-ask` · Pergunte-me qualquer coisa

- O campo da central Copiloto passa a funcionar: a pergunta vai ao provedor de IA junto com remetente, assunto, data e
  prévia (até 200 caracteres) das 60 mensagens mais recentes da Caixa de entrada. Corpos completos não são enviados.
- Exige o consentimento das contas envolvidas; o diálogo concede para todas de uma vez.
- A resposta cita as mensagens como [n]; as citadas aparecem abaixo como cartões que abrem a mensagem.
- Montagem do pedido e leitura das citações em `CopilotAskPrompt`, testadas.
- Limitação: só enxerga as 60 mensagens mais recentes; perguntas sobre mensagens antigas ficam sem resposta.

## 9. Fase 4 — Funcionalidades adicionais sugeridas

Cada uma seria um PR próprio, na mesma disciplina de flag e revert. Ordenadas pelo que parece mais útil para o uso
visto nas capturas (notificações de aprovação de um sistema corporativo).

| PR |           Funcionalidade            |                                             O que faz                                              | Usa IA  |
|----|-------------------------------------|----------------------------------------------------------------------------------------------------|---------|
| 17 | Ações rápidas em e-mails de sistema | Detecta o botão principal do e-mail ("VER DETALHES") e o oferece na lista e na notificação.        | Não     |
| 18 | Agrupar notificações automáticas    | Junta e-mails repetidos do mesmo sistema (ex.: "Novo movimento aguardando aprovação") num só item. | Não     |
| 19 | Lembrete de acompanhamento          | "Lembrar se ninguém responder em N dias" ao enviar.                                                | Não     |
| 20 | Modelos de resposta                 | Respostas prontas reutilizáveis, com campos variáveis.                                             | Não     |
| 21 | Traduzir mensagem recebida          | Botão de tradução na leitura.                                                                      | Sim     |
| 22 | Extrair tarefas e datas             | Encontra prazos e compromissos e oferece criar evento na agenda.                                   | Sim     |
| 23 | Resumo de anexos                    | Resume PDF e documentos anexados.                                                                  | Sim     |
| 24 | Revisão antes de enviar             | Aponta anexo esquecido, destinatário faltando, tom inadequado.                                     | Parcial |
| 25 | Alerta de phishing                  | Avisa sobre remetente falsificado e links que não batem com o texto.                               | Parcial |
| 26 | Busca em linguagem natural          | "e-mails do Carlos sobre materiais na semana passada".                                             | Sim     |
| 27 | Resumo diário                       | Notificação matinal com o que chegou de importante.                                                | Sim     |
| 28 | Ditado por voz na redação           | Dita a instrução ou o corpo do e-mail.                                                             | Não     |
| 29 | IA no aparelho                      | Provedor alternativo que roda localmente, sem enviar conteúdo para fora, em aparelhos compatíveis. | Sim     |
| 30 | Sincronizar fixados e adiados       | Leva alfinete e adiamento para outros aparelhos via IMAP, quando o servidor permitir.              | Não     |

O **SecureSend** da captura não entra como PR novo: o app já cifra mensagens com OpenPGP. Se a ideia for outra
(mensagem com senha e prazo de validade, aberta por link), isso exige um servidor próprio e fica fora deste plano.

## 10. Ordem e dependências

```text
PR-00 ─► PR-01 ─┬─► PR-02 ─┬─► PR-03
                │          ├─► PR-04 ─► PR-05
                │          └─► PR-11 ─┬─► PR-12 ─► PR-13
                │                     ├─► PR-14
                │                     ├─► PR-15
                │                     └─► PR-16
                ├─► PR-06
                ├─► PR-07
                ├─► PR-08 ─► PR-09
                └─► PR-10
```

As fases 1 e 2 são independentes entre si e podem andar em paralelo. Sugestão de primeira entrega testável:
PR-00, PR-01, PR-02 e PR-03, que já colocam o "Resumir esta conversa" funcionando no aparelho.

## 11. Decisões

Tomadas em 12/11/2026:

1. **Provedor de IA.** Chave do OpenRouter, no formato da API da OpenAI, para os testes. Endereço, chave e modelo
   ficam personalizáveis nas configurações (PR-02).
2. **E-mail corporativo e LGPD.** Aceito seguir com o consentimento por conta do PR-02.
3. **Nome e identidade do app.** Mantidos por enquanto. A troca de nome, ícone e identificador do pacote fica para um
   PR posterior e é obrigatória antes de distribuir o APK além de teste pessoal, porque são marcas do Thunderbird.

Mantida como recomendação do plano:

4. **Rastreamento de leitura por imagem invisível.** Não implementar. Contraria a proposta de privacidade do
   Thunderbird, exige um servidor para registrar as aberturas e é bloqueado por boa parte dos clientes de e-mail. O
   PR-15 cobre o caso com confirmações de leitura consentidas.

5. **Aplicativo alvo.** Só `app-thunderbird` é compilado e testado. O `app-k9mail` continua no repositório, sem uso,
   para manter a sincronização com o upstream simples.

