# PR-88 — Revisão geral do `develop` (PRs 72 a 87)

Revisão estática: nada foi compilado nem executado neste ambiente. A única verificação é o CI do PR. Nenhuma
funcionalidade foi testada no celular. Não foram tocados a tela "Escrever com IA" nem o chip de assinatura da redação.

Legenda: **corrigido** = corrigido neste PR, com teste; **aberto** = só listado.

## Resumo

| Gravidade | Qtde |          Situação           |
|-----------|------|-----------------------------|
| Crítico   | 0    | —                           |
| Alto      | 2    | corrigidos                  |
| Médio     | 6    | 5 corrigidos, 1 aberto (M6) |
| Baixo     | 4    | abertos                     |

## Alto

### A1. Entrada por voz sempre dizia "indisponível" no Android 11+ — corrigido

- Arquivo: `feature/ai/internal/src/main/AndroidManifest.xml` (sem `<queries>`);
  uso em `feature/ai/internal/.../voice/VoiceInputButton.kt:123` e
  `legacy/ui/legacy/.../voice/VoiceDictationHelper.kt` (`intent.resolveActivity(...) == null`).
- Cenário: no Android 11 ou superior, sem declarar `android.speech.action.RECOGNIZE_SPEECH` em `<queries>`, o
  `resolveActivity` não enxerga o reconhecedor de voz. Todo toque no microfone (Escrever, Copiloto, comandos de voz do
  PR-87) mostra "entrada por voz indisponível", mesmo com o serviço instalado.
- Correção: `<queries>` com a ação no manifesto do módulo (o merge leva ao app). Teste: `VoiceManifestTest`.

### A2. Restaurar um backup zerava o teto mensal de gastos (PR-80 × PR-78) — corrigido

- Arquivo: `feature/ai/internal/.../backup/MandaiBackupRepository.kt:164-180` (`restoreAi`) e `BackupModels.kt`
  (`AiBackup` não tinha o campo).
- Cenário: o usuário define teto de US$ 10, exporta o backup, reinstala e restaura. `restoreAi` cria um `AiSettings`
  novo sem `monthlyLimitUsd`, que volta a 0 (= sem teto). As chamadas automáticas (agenda, tarefas, regras, briefing)
  voltam a gastar sem limite e sem aviso.
- Correção: o backup passa a levar `monthlyLimitUsd` (opcional; backups antigos mantêm o teto instalado; valor
  negativo ou não finito é ignorado). Testes em `DefaultMandaiBackupRepositoryTest`.

## Médio

### M1. A flag `ai_usage` desligava o registro de custo, e com ele o teto — corrigido

- Arquivo: `feature/ai/internal/.../FeatureAiModule.kt:170-176` (`isEnabled` do `DefaultAiUsageRecorder`).
- Cenário: `DefaultAiTextGenerator` bloqueia as chamadas automáticas pelo total gravado. Com `ai_usage` desligada (o
  padrão no release) nada é gravado, então um teto já definido nunca é atingido.
- Correção: o registrador sempre grava; a flag controla só a tela do relatório.
  Sem teste novo: é fiação do Koin, e o `DefaultAiUsageRecorder` já é coberto.

### M2. Resumo do briefing enviava assuntos de follow-up sem checar o consentimento da conta — corrigido

- Arquivo: `feature/ai/internal/.../briefing/BriefingViewModel.kt` e `BriefingSummaryPrompt.kt:50`.
- Cenário: o assunto de lembretes de follow-up (e títulos de tarefas e compromissos) de uma conta sem consentimento ia
  ao provedor quando o usuário abria o briefing. Não ia corpo, remetente nem link.
- Correção: `BriefingViewModel` consulta `AiConsentRepository` e só envia à IA os itens de contas com consentimento.
  A tela continua mostrando tudo; sem nenhuma conta com consentimento, não há chamada nem resumo.
  Testes em `BriefingViewModelTest`.

### M3. Três varreduras periódicas sem restrição de bateria — corrigido

- Arquivos: `legacy/ui/legacy/.../autocalendar/AutoCalendarScheduler.kt`, `tasks/TasksScheduler.kt`,
  `rule/MailRuleScheduler.kt`.
- Cenário: agenda, tarefas e regras varriam a caixa de entrada sem `setRequiresBatteryNotLow`, e as regras a cada
  15 min. Parte do trabalho é local e deve rodar offline, por isso **não** foi adicionada restrição de rede.
- Correção: as três ganharam `setRequiresBatteryNotLow(true)`; as regras passaram para 30 min
  (`RuleScanPlan.INTERVAL_MINUTES`, testado em `RuleScanPlanTest`). A restrição em si só é verificada pela compilação
  e pelo celular: o módulo legado não tem testes de agendador. Os nomes de trabalho únicos são distintos e nenhum
  agendador é iniciado duas vezes (`BaseApplication.kt:91-95`), então não havia trabalho duplicado.

### M4. Backup não cobria regras, assinaturas nem histórico de assinaturas — corrigido

- Arquivos: `backup/BackupModels.kt` (`BackupPayload`), `backup/BackupMailModels.kt` (novo) e
  `backup/MandaiBackupRepository.kt`.
- Cenário: restaurar em outro aparelho perdia as regras automáticas (PR-83), as assinaturas por conta (PR-86) e o
  histórico de remetentes cancelados (PR-82).
- Correção: três seções novas no payload, validadas antes da primeira escrita (ação desconhecida, regra sem condição,
  padrão de assinatura que aponta para assinatura inexistente). Backup antigo, sem as seções, deixa o que está
  instalado como está. Aparecem na tela de backup, em inglês e pt-BR. Testes em `DefaultMandaiBackupRepositoryTest`.
- Limite conhecido: as assinaturas são gravadas pelo id da conta; só voltam a valer se a mesma conta for adicionada
  com o mesmo id (mesma limitação de tarefas e follow-ups). O consentimento fica de fora de propósito: precisa ser
  dado de novo.

### M5. O widget agendava atualização a cada 30 min mesmo sem widget na tela inicial — corrigido

- Arquivos: `feature/widget/mandai/.../MandaiWidgetScheduler.kt`, `MandaiWidgetReceiver.kt`, `KoinModule.kt`.
- Cenário: com `home_widget` ligada, o trabalho rodava sempre, mesmo sem instância do widget.
- Correção: só agenda com a flag ligada e pelo menos um widget instalado (`WidgetSchedulePlan`, testado em
  `WidgetSchedulePlanTest`). O receiver reavalia ao adicionar o primeiro widget (`onEnabled`) e cancela ao remover o
  último (`onDisabled`).

### M6. Estados de falha e consentimento só são exercitáveis no aparelho — aberto

- As telas novas (regras, anexos, voz, assinaturas) só têm testes de ViewModel e de componente; o fluxo com a
  permissão `RECORD_AUDIO` negada e com notificações bloqueadas depende do roteiro de teste manual.

## Baixo

- **B1.** `AiPurpose.Phishing` (`AiPurpose.kt:50`) é marcada como automática, mas nenhuma chamada a usa.
- **B2.** `AndroidAiUsageNotifier.kt:60` usa `NOTIFICATION_ID = 80` e `AutoCalendarNotifications.kt:114` notifica sem
  tag; o espaço de IDs é pequeno e pode colidir com IDs do app original. Sem colisão encontrada hoje.
- **B3.** O briefing diário usa período de 24 h com atraso inicial (`DailyBriefingScheduler.kt:72`); com Doze o
  horário pode escorregar alguns minutos.
- **B4.** O teste de conexão (`ui/AiSettingsViewModel.kt:158`) chama o cliente direto, sem passar por
  `DefaultAiTextGenerator`. Fica fora do teto, mas o cliente ainda registra o custo (tokens mínimos).

## O que foi conferido e está certo

- **Chamadas de IA:** todas as origens de texto (ViewModels e extratores em `feature/ai/internal`) passam por `DefaultAiTextGenerator` (disponibilidade, configuração, teto
  para chamadas automáticas) e o registro de custo fica em `OpenAiCompatibleChatClient.kt:123`. O teste de conexão é
  a única exceção (B4).
- **Flags:** 53 chaves em `thunderbird_mobile_featureflag.catalog.json`, sem duplicatas. Todas as flags dos PRs 72-87
  são `false` por padrão e `true` só no debug do Thunderbird; o release e o k9 não ligam nada.
- **Koin:** nenhuma definição duplicada nos módulos do fork. As repetições que a busca acha estão nos módulos do projeto
  original, onde são variantes `noop`/`link`/`googleplay`, e em *previews*.
- **Strings:** os módulos do fork (IA, widget, `feature/mail/message/*`) não têm texto sem `values-pt-rBR`. As faltas
  que aparecem são de módulos do projeto original, traduzidos pelo Weblate.
- **Canais de notificação:** `daily_briefing`, `tasks`, `auto_calendar`, `follow_up_reminders`, `telegram_replies`,
  `ai_usage`: um por funcionalidade, sem repetição, todos com nome e descrição em string.
  Briefing, tarefas, agenda e Telegram checam `areNotificationsEnabled`/`POST_NOTIFICATIONS`; briefing também captura `SecurityException`. Follow-up e adiar não foram conferidos nesse ponto.
- **Permissões:** `RECORD_AUDIO` é pedida com explicação antes, a recusa mostra aviso, e `ActivityNotFoundException`
  é tratada nos dois fluxos de voz.

