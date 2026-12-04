# PR-88 — Revisão geral do `develop` (PRs 72 a 87)

Revisão estática: nada foi compilado nem executado neste ambiente. A única verificação é o CI do PR. Nenhuma
funcionalidade foi testada no celular. Não foram tocados a tela "Escrever com IA" nem o chip de assinatura da redação.

Legenda: **corrigido** = corrigido neste PR, com teste; **aberto** = só listado.

## Resumo

| Gravidade | Qtde | Situação                |
|-----------|------|-------------------------|
| Crítico   | 0    | —                       |
| Alto      | 2    | corrigidos              |
| Médio     | 6    | 1 corrigido, 5 abertos  |
| Baixo     | 4    | abertos                 |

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

### M2. Resumo do briefing envia assuntos de follow-up sem checar o consentimento da conta — aberto
- Arquivo: `feature/ai/internal/.../briefing/BriefingSummaryPrompt.kt:50` e `BriefingViewModel.kt:81`.
- Cenário: `BriefingViewModel` não consulta `AiConsentRepository`. O assunto de lembretes de follow-up de uma conta
  sem consentimento vai ao provedor quando o usuário abre o briefing. Não vai corpo, remetente nem link. Os demais
  pontos de envio (resumo, tradução, anexos, tarefas, agenda, regras, rascunho por voz) checam o consentimento ou só
  enviam texto digitado pelo usuário.
- Sugestão: filtrar `reminders`/`tasks` por contas com consentimento antes de montar o prompt.

### M3. Três varreduras periódicas independentes, sem restrição de bateria — aberto
- Arquivos: `legacy/ui/legacy/.../autocalendar/AutoCalendarScheduler.kt:42`, `tasks/TasksScheduler.kt:42`,
  `rule/MailRuleScheduler.kt:36` (sem `Constraints`); `briefing/DailyBriefingScheduler.kt` e
  `feature/widget/mandai/.../MandaiWidgetScheduler.kt`.
- Cenário: agenda, tarefas e regras varrem a caixa de entrada cada uma no seu intervalo (regras a cada 15 min), todas
  sem `setRequiresBatteryNotLow`. Parte do trabalho é local e deve rodar offline, por isso **não** foi adicionada
  restrição de rede. O custo de IA já é limitado pelo pré-filtro e pelo teto.
- Sugestão: `setRequiresBatteryNotLow(true)` nas três e um intervalo mínimo de 30 min para regras.
  Os nomes de trabalho únicos são distintos e nenhum agendador é iniciado duas vezes
  (`BaseApplication.kt:91-95`), então não há trabalho duplicado.

### M4. Backup não cobre regras, assinaturas nem histórico de assinaturas — aberto
- Arquivos: `BackupModels.kt:35-45` (`BackupPayload`) contra `MailRuleConfigStore`, `SignatureConfigStore`,
  `SubscriptionHistoryConfigStore`, `PinnedMessageConfigStore`, `SnoozedMessageConfigStore`.
- Cenário: o usuário restaura em outro aparelho e perde as regras automáticas (PR-83) e as assinaturas por conta
  (PR-86). O consentimento fica de fora de propósito: precisa ser dado de novo.
- Sugestão: seções `Rules` e `Signatures` no payload, com versão do esquema.

### M5. O widget agenda uma atualização a cada 30 min mesmo sem widget na tela inicial — aberto
- Arquivo: `feature/widget/mandai/.../MandaiWidgetScheduler.kt:21-34`.
- Cenário: com `home_widget` ligada, o trabalho roda sempre, mesmo sem instância do widget. Custo pequeno, só leitura
  local.
- Sugestão: agendar em `onEnabled` do receiver e cancelar em `onDisabled`.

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
