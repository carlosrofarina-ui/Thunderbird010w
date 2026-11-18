# Plano — contas Gmail e Outlook no MandAI

Plano criado em 14/11/2026 a pedido do dono do projeto: fazer contas Gmail e Outlook funcionarem no MandAI com login
próprio ("Entrar com Google" / "Entrar com Microsoft"), sem depender das credenciais do Thunderbird.

## 1. Situação atual

O suporte técnico já existe no código herdado; o que falta é **identidade própria** junto ao Google e à Microsoft.

|       Item       |                                                                                        Situação hoje                                                                                         |
|------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Protocolo        | IMAP + SMTP com OAuth 2.0 (biblioteca AppAuth). Funciona para Gmail, Outlook.com, Hotmail e Microsoft 365.                                                                                   |
| Detecção         | Ao digitar o e-mail, o autodiscovery acha o servidor; se o host está em `TbOAuthConfigurationFactory`, o app abre o login OAuth no navegador.                                                |
| Credenciais      | `app-thunderbird/src/{debug,daily,beta,release}/kotlin/.../auth/TbOAuthConfigurationFactory.kt` usam os **client IDs do Thunderbird** (Google `560629489500-...`, Microsoft `e6f8716e-...`). |
| Redirecionamento | Google: `<applicationId>:/oauth2redirect`. Microsoft: `msauth://<applicationId>/<hash da assinatura>`. O filtro de intent está em `legacy/common/src/main/AndroidManifest.xml`.              |
| applicationId    | `net.thunderbird.android(.debug)`, mantido no PR-17 de propósito.                                                                                                                            |
| Assinatura       | APK de teste assinado com a chave do fork (segredo `FORK_DEBUG_KEYSTORE_BASE64`), **diferente** da chave do Thunderbird.                                                                     |

Consequências:

- A tela de consentimento mostra **"Thunderbird"**, não "MandAI".
- O cliente Google de debug do Thunderbird provavelmente está em modo de teste, restrito à equipe deles: o login Gmail
  no APK debug tende a falhar com "acesso bloqueado".
- O redirecionamento Microsoft usa o hash da assinatura do Thunderbird debug; com a chave do fork pode funcionar (a
  Microsoft só confere o texto da URI no fluxo pelo navegador), mas não é garantido.
- Usar as credenciais de outro projeto num app com outra marca viola os termos do Google e da Microsoft e pode ser
  revogado a qualquer momento. **Para distribuir, credenciais próprias são obrigatórias.**

## 2. O que cada provedor exige

### Google (Gmail)

- Projeto no Google Cloud Console, tela de consentimento OAuth (nome MandAI, logo, e-mail de suporte, links de
  política de privacidade e termos) e um cliente OAuth do tipo **Android** (nome do pacote + SHA-1 da chave de
  assinatura). O código usa redirecionamento por esquema personalizado: é preciso ligar "Ativar esquema de URI
  personalizado" nas configurações avançadas do cliente Android (confirmar o nome exato do campo na hora).
- O escopo `https://mail.google.com/` (acesso IMAP completo) é **restrito**. Isso define três estágios:

|         Estágio          |                      Quem consegue entrar                       |                                                                                                 Limitações                                                                                                 |
|--------------------------|-----------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Teste                    | Até 100 contas cadastradas manualmente como "usuários de teste" | O login **expira a cada 7 dias** (refresh token), o usuário precisa entrar de novo. Aviso "app não verificado".                                                                                            |
| Produção sem verificação | Até 100 usuários no total                                       | Aviso "o Google não verificou este app".                                                                                                                                                                   |
| Produção verificada      | Qualquer pessoa                                                 | Exige domínio próprio verificado, site e política de privacidade nele, vídeo demonstrando o uso dos dados e **avaliação de segurança anual (CASA)** feita por laboratório credenciado, paga. Leva semanas. |

- Alternativa imediata sem OAuth: **senha de app** do Google (conta com verificação em duas etapas → "Senhas de app"),
  configurada como IMAP comum. Já funciona hoje, sem código novo.

### Microsoft (Outlook.com, Hotmail, Microsoft 365)

- Registro de aplicativo no Microsoft Entra (portal.azure.com, gratuito com qualquer conta Microsoft): tipos de conta
  "qualquer diretório organizacional e contas pessoais", plataforma **Android** com nome do pacote + hash da
  assinatura (o portal gera a URI `msauth://...`), permissões delegadas `IMAP.AccessAsUser.All`, `SMTP.Send`,
  `offline_access`, `openid`, `email`, `profile`.
- Contas pessoais (Outlook.com/Hotmail) funcionam sem verificação.
- Contas corporativas (Microsoft 365): muitas empresas bloqueiam consentimento a apps de "editor não verificado" ou
  exigem aprovação do administrador; algumas desligam IMAP/SMTP AUTH. A **verificação de editor** exige uma conta no
  programa de parceiros da Microsoft (gratuita) e domínio próprio.
- Senha comum não funciona mais no Outlook.com: OAuth é obrigatório.

## 3. Decisões do dono do projeto (pendentes)

1. **applicationId definitivo** (ex.: `br.com.<suaempresa>.mandai`). As credenciais Google e Microsoft ficam
   amarradas a ele; trocar depois obriga a refazer os registros. Trocar exige desinstalar o app e recadastrar as
   contas e a chave da OpenRouter (uma vez só).
2. **Domínio e site** para política de privacidade e termos (necessário para o Google em produção e para a
   verificação Microsoft). Uma página simples basta no início.
3. **Quem cria as contas de desenvolvedor**: Google Cloud e Microsoft Entra precisam ser criados pelo dono do projeto
   (eu passo o passo a passo e os valores a preencher; não tenho como criar).
4. **Público inicial**: só uso próprio/equipe (até 100 contas Gmail, modo teste) ou distribuição pública (exige a
   verificação CASA do Google, paga e anual).

## 4. Etapas e PRs

### Etapa 0 · Diagnóstico (usuário, 10 minutos, sem código)

Com o APK atual, tentar adicionar uma conta Gmail e uma Outlook e anotar o que aparece (tela de consentimento, erro,
mensagem). Isso diz se as credenciais herdadas funcionam provisoriamente enquanto as próprias não ficam prontas.

### PR-19 · `feat/19-signing-fingerprints` · Impressões digitais da assinatura no CI

- Passo no workflow `Fork - Build test APK` que imprime no resumo da execução o **SHA-1** (Google) e o **hash
  base64 do SHA-1** (Microsoft) da chave do fork. Não é segredo: são dados públicos do certificado.
- Sem mudança no app. Serve para preencher os registros no Google e na Microsoft.

### Etapa 1 · Registros (usuário, com roteiro passo a passo)

Criar o projeto Google Cloud + cliente Android e o registro Microsoft Entra usando o applicationId decidido e as
impressões do PR-19. Guardar os client IDs como segredos do repositório: `MANDAI_GOOGLE_CLIENT_ID` e
`MANDAI_MICROSOFT_CLIENT_ID` (client IDs não são senha, mas ficam fora do código para trocar sem commit).

### PR-20 · `feat/20-application-id` · Pacote próprio

- `applicationId` novo em `app-thunderbird/build.gradle.kts`, mantendo os sufixos `.debug`, `.daily`, `.beta`.
- Os demais provedores (AOL, Yahoo, Fastmail) usam `${applicationId}://oauth2redirect` e seguem o pacote
  automaticamente, mas os clientes deles são do Thunderbird: ficam desativados no fork ou passam a usar senha de app
  (decidir no PR; Yahoo e AOL aceitam senha de app).
- Avisar no roteiro: desinstalar o app antigo antes de instalar.

### PR-21 · `feat/21-own-oauth-clients` · Credenciais próprias Google e Microsoft

- `TbOAuthConfigurationFactory` passa a ler os client IDs de `BuildConfig` (preenchidos pelo Gradle a partir dos
  segredos do CI) e monta o redirecionamento Microsoft com o hash vindo do mesmo lugar.
- Feature flag `mandai_own_oauth_clients`: ligada usa as credenciais MandAI; desligada volta às herdadas (só faz
  sentido enquanto o pacote antigo existir; depois do PR-20 a flag serve para desligar Gmail/Outlook por OAuth se
  algo der errado).
- Escopo Google ganha `openid email` para ler o endereço da conta após o login (usado no PR-22).
- Contas já cadastradas com o cliente do Thunderbird pedem novo login (o refresh token é do cliente antigo); o app
  já mostra a notificação de "entrar de novo".
- Testes: unidade da fábrica (hosts → configuração correta, redirecionamentos bem formados).

### PR-22 · `feat/22-provider-picker` · Tela "Adicionar conta" com Google e Microsoft

- Primeira tela da configuração de conta com três botões: **Entrar com Google**, **Entrar com Microsoft**,
  **Outro e-mail (IMAP)**, no estilo do Canary.
- Google/Microsoft abrem o OAuth direto, sem pedir o e-mail antes; o endereço vem do `id_token` (`email`) e o
  servidor é preenchido pela configuração conhecida (sem autodiscovery). "Outro e-mail" segue o fluxo atual.
- Atrás de flag `mandai_provider_picker`; com a flag desligada, o fluxo atual não muda.
- Botões seguindo as diretrizes de marca do Google ("Sign in with Google") e da Microsoft.

### PR-23 · `feat/23-oauth-errors` · Mensagens de erro em português

Traduzir para mensagens claras os erros comuns: "app em teste / não verificado", "sua empresa exige aprovação do
administrador", "IMAP desativado na conta" (com link para ativar no Outlook/Gmail), "login expirou" (o caso dos 7
dias no modo teste do Google).

### Etapa 2 · Publicação (quando for distribuir)

- Google: domínio verificado, site com política de privacidade, vídeo de demonstração, pedido de verificação e
  avaliação CASA anual.
- Microsoft: verificação de editor (programa de parceiros + domínio).
- Chave de assinatura de **release** própria: os registros Google/Microsoft recebem também o SHA-1 dela.

## 5. Fora do escopo (por ora)

- Gmail API e Microsoft Graph no lugar de IMAP: mais trabalho, os mesmos escopos restritos e a mesma verificação.
  Só valem a pena para recursos que o IMAP não oferece (ex.: categorias do Gmail, Focused Inbox).
- Login com o seletor de contas do Android (Google Play Services): exige outro tipo de integração e não funciona
  na variante FOSS.

## 6. Ordem

```
Etapa 0 (diagnóstico) ─► decisões ─► PR-19 ─► Etapa 1 (registros) ─► PR-20 ─► PR-21 ─► PR-22 ─► PR-23
```

PR-19 pode sair já. PR-20 e PR-21 dependem das decisões 1 e 3; PR-22 e PR-23 dependem do PR-21.
