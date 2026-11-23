# MandAI Web

Cliente de e-mail web com IA do MandAI. Plano completo em [`docs/fork/plano-web.md`](../docs/fork/plano-web.md).

Estado atual (W8): login do painel, contas IMAP/SMTP, leitura, escrita, IA (OpenRouter: resumo, resposta sugerida,
"o que fazer?" e o AssistAI dos não lidos), revisão de segurança (W7), Codespaces para teste e guia de migração para a
VPS (W8, [`docs/fork/web-vps.md`](../docs/fork/web-vps.md)).

[![Abrir no Codespaces](https://github.com/codespaces/badge.svg)](https://codespaces.new/carlosrofarina-ui/Thunderbird010w?quickstart=1)

## Estrutura

|          Pasta / arquivo           |                                   O que é                                   |
|------------------------------------|-----------------------------------------------------------------------------|
| `server/src/`                      | Servidor Fastify (TypeScript): login, sessões, banco, criptografia, e-mail e IA (`ai/`). |
| `server/test/`                     | Testes do servidor (vitest).                                                |
| `client/`                          | Tela em React + Vite. O build vai para `dist/client` e é servido pelo Fastify. |
| `e2e/`                             | Testes de tela (Playwright) que também tiram os prints do CI. `e2e/server.ts` é o servidor de teste, com uma OpenRouter falsa. |
| `scripts/`                         | `codespaces-start.sh` (teste no Codespaces), `backup.sh` e `restore.sh` (VPS). O CLI de banco é `server/src/cli/backup.ts`. |
| `Dockerfile`, `docker-compose.yml` | Imagem de produção e o conjunto para a VPS (com Caddy e HTTPS automático).  |

## Variáveis de ambiente

|         Variável          | Obrigatória |                                     Para que serve                                      |
|---------------------------|-------------|-----------------------------------------------------------------------------------------|
| `MANDAI_SECRET`           | sim         | Chave mestra (mín. 32 caracteres). Protege as senhas guardadas. `openssl rand -base64 48` |
| `MANDAI_ADMIN_USER`       | 1º início   | Usuário do primeiro administrador (só com o banco vazio).                               |
| `MANDAI_ADMIN_PASSWORD`   | 1º início   | Senha do primeiro administrador (mín. 12 caracteres).                                   |
| `MANDAI_DATA_DIR`         | não         | Pasta do banco (padrão `./data`; no Docker, `/data`).                                   |
| `PORT`                    | não         | Porta HTTP (padrão 8080).                                                               |
| `MANDAI_TRUSTED_PROXY`    | não         | IPs/CIDRs dos proxies confiáveis, separados por vírgula. Só deles o `X-Forwarded-For` é aceito (IP real no limite de tentativas). Padrão: nenhum. O compose usa a sub-rede fixa `172.30.42.0/24`. |
| `MANDAI_COOKIE_SECURE`    | não         | `false` só para testes locais sem HTTPS fora de `localhost`.                            |
| `MANDAI_SESSION_TTL_HOURS`| não         | Duração absoluta da sessão (padrão 12 h).                                               |
| `MANDAI_SESSION_IDLE_MINUTES` | não     | Sessão sem uso por este tempo cai (padrão 120 min).                                     |
| `MANDAI_SECRET_ID`        | não         | Id da chave mestra atual (padrão `k1`), gravado nos segredos cifrados. Muda a cada rotação (veja `SECURITY.md`). |
| `MANDAI_ALLOW_PRIVATE_MAIL_HOSTS` | não | `true` só em testes (GreenMail): permite servidores de e-mail em rede local/loopback. **Nunca em produção.** |
| `MANDAI_ALLOW_INSECURE_MAIL` | não | `true` só em testes: permite IMAP/SMTP sem criptografia (senha em texto claro). **Nunca em produção.** |
| `MANDAI_EXTRA_MAIL_PORTS` | não | Portas extras para IMAP/SMTP, separadas por vírgula. Padrão: IMAP 143/993, SMTP 25/465/587/2525. |

## Conta somente leitura

Se o IMAP conecta mas o SMTP não (ex.: porta de envio bloqueada para o IP do servidor), a tela permite salvar a conta como
somente leitura. Detalhes em [`docs/fork/web-conta-somente-leitura.md`](../docs/fork/web-conta-somente-leitura.md).

## IA (OpenRouter)

Em **Configurar IA** cada usuário cola a própria chave da OpenRouter e, se quiser, o modelo (padrão `openrouter/auto`,
o mesmo do app Android). No leitor há **✨ Resumir**, **Sugerir resposta** (abre a escrita com o texto no campo, para
revisar; nunca envia sozinho) e **O que fazer?**. **✨ AssistAI** resume os últimos 5, 10 ou 20 e-mails não lidos da
Caixa de entrada, com um cartão por mensagem e o link "Abrir". Os prompts estão em `server/src/ai/prompts.ts` (pt-BR).

Endpoints (todos com sessão e CSRF): `GET/PUT/DELETE /api/ai/settings`,
`POST /api/accounts/:id/messages/:uid/ai/{summary,reply,actions}` e `POST /api/accounts/:id/ai/digest`.

Nos testes, `buildApp({ ai: { client: { fetch, url } } })` injeta uma OpenRouter falsa; não existe variável de ambiente
para isso.

## Rodar no computador

```bash
cd web
npm ci
npm run build
MANDAI_SECRET=$(openssl rand -base64 48) MANDAI_ADMIN_USER=admin MANDAI_ADMIN_PASSWORD=troque-esta-senha npm start
# abrir http://localhost:8080
```

Desenvolvimento com recarga automática: `npm run dev:server` (com as mesmas variáveis) e, em outro terminal,
`npm run dev:client` (abre em http://localhost:5173).

Verificações: `npm run typecheck`, `npm run lint`, `npm test`, `npx playwright test`.

## Testar no Codespaces (com contas de e-mail reais)

Para testar sem VPS e sem instalar nada no computador. O Codespaces é um ambiente de **teste**: descartável, sem HTTPS
próprio (o GitHub encaminha a porta por HTTPS) e com credenciais geradas na hora.

1. Clique em **Abrir no Codespaces** (botão acima) e aguarde. O primeiro build roda `npm ci && npm run build`
   sozinho (alguns minutos).
2. No terminal do Codespaces: `cd web && ./scripts/codespaces-start.sh`.
3. Na primeira execução o script gera uma `MANDAI_SECRET` e uma senha de administrador aleatórias, grava em
   `web/.codespaces.env` (fora do git) e **mostra a senha uma vez**. Anote-a.
4. Abra a porta 8080 na aba **Portas** (no Codespaces a porta já nasce **Privada**, só você acessa: confira a coluna Visibilidade) e entre com o usuário
   `admin` e a senha mostrada.
5. Cadastre a conta de e-mail:
   - Gmail: ative a verificação em duas etapas, crie uma **senha de app** em
     https://myaccount.google.com/apppasswords e use `imap.gmail.com` (993, SSL/TLS) e `smtp.gmail.com`
     (465 SSL/TLS ou 587 STARTTLS).
   - Outlook/Hotmail: crie uma senha de app na conta Microsoft (segurança, verificação em duas etapas) e use
     `outlook.office365.com` (993) e `smtp-mail.outlook.com` (587 STARTTLS). Contas corporativas do Microsoft 365 podem
     ter o IMAP/SMTP básico desativado pelo administrador do tenant.
   - Outros provedores: senha normal ou senha de app, conforme o provedor.
6. Em **Configurar IA**, cole uma chave da OpenRouter (de preferência com limite de gasto baixo) e teste Resumir,
   Sugerir resposta, O que fazer? e AssistAI.
7. Anote o que não funcionar (sem senhas nem conteúdo de e-mails) para virar correção.

O que **não** fazer:

- Não cole senhas, senhas de app, chaves da OpenRouter, `MANDAI_SECRET` nem o conteúdo de `.codespaces.env` em issues,
  PRs, comentários ou prints. Se precisar mostrar um erro, apague dados pessoais antes.
- Não mude a visibilidade da porta para **Pública** e não compartilhe o link da porta.
- Não ative `MANDAI_ALLOW_PRIVATE_MAIL_HOSTS` nem `MANDAI_ALLOW_INSECURE_MAIL` (o script os mantém desligados).
- Não use a mesma senha de app depois do teste: **revogue** as senhas de app e a chave da OpenRouter criadas só para
  testar.
- Não deixe o Codespaces ligado: ele consome as horas grátis e mantém suas credenciais ativas.

Ao terminar:

1. Pare o servidor (`Ctrl+C`) e apague os dados de teste: `cd web && ./scripts/codespaces-start.sh --reset`.
2. Revogue as senhas de app (Google/Microsoft) e a chave da OpenRouter usadas.
3. Pare o Codespaces (menu do Codespaces > **Stop current codespace**) e, se não for reutilizar, apague-o em
   https://github.com/codespaces. Ele também para sozinho depois de um tempo sem uso (configurável nas
   configurações do GitHub).

## Subir na VPS

Guia completo, com DNS, firewall, Docker, HTTPS, backup, atualização e reversão:
[`docs/fork/web-vps.md`](../docs/fork/web-vps.md). Se a VPS já tem Caddy/Nginx nas portas 80/443, use só o app
(`docker-compose.shared-proxy.yml` + `deploy/Caddyfile.host-snippet`): veja a seção "VPS que já tem Caddy/Nginx: só
o app" no guia. Resumo:

1. Instale Docker na VPS e aponte o domínio para o IP dela.
2. Copie a pasta `web/`, crie `.env` a partir de `.env.example` e preencha.
3. `docker compose up -d --build`.
4. Abra `https://<seu domínio>` e entre com o administrador.

O banco fica no volume `mandai-data`. Backup: `./scripts/backup.sh` (cópia consistente com o app ligado, em
`backups/`) e `./scripts/restore.sh <arquivo>`. Guarde também o `MANDAI_SECRET`, fora da VPS.

## Segurança já implementada

Resumo abaixo; achados, riscos aceitos, rotação da chave e operação em `SECURITY.md`.

- Senha do painel com Argon2id; sessão em cookie `HttpOnly`, `Secure`, `SameSite=Strict`, guardada no banco só como hash.
- Token CSRF obrigatório em todo pedido que altera estado com sessão aberta; login só aceita JSON e checa a origem.
- Limite de tentativas: 5 erros em 15 minutos bloqueiam por 15 minutos o IP e o par IP+usuário; contra o mesmo
  usuário vindo de vários IPs há só atraso progressivo (1 s, 2 s, 4 s… até 30 s), para ninguém conseguir trancar o
  administrador; nessa fase também só uma tentativa por vez para aquele usuário. Cada tentativa é reservada antes de
  conferir a senha, então logins em paralelo não furam o limite. No máximo 8 logins sendo verificados ao mesmo tempo.
  IPv6 é contado por prefixo /64.
- Mesma resposta (e tempo parecido) para usuário inexistente e senha errada.
- Cabeçalhos CSP, `X-Frame-Options`, `nosniff`, `Referrer-Policy`; HSTS pelo Caddy.
- `SecretBox` (AES-256-GCM, chave derivada de `MANDAI_SECRET` por HKDF) cifra as senhas das contas de e-mail, com o id
  da conta como dado associado (um valor copiado para outra conta não decifra). A senha nunca volta para o navegador.
- Contas de e-mail: o servidor só conecta em hosts públicos (resolve o nome, recusa IPs privados/locais e conecta no
  IP verificado, com o nome original no SNI/certificado). Conexão sem criptografia é recusada fora dos testes.
- Uma conexão IMAP por pedido (conecta, executa, LOGOUT), com tempo limite de conexão e de inatividade.
- Leitura de e-mail: o HTML é limpo no servidor (`sanitize-html`: sem scripts, eventos, formulários, iframes,
  `<style>`, `<link>`, `<base>`; links só http(s)/mailto; estilos inline com `url()`/`@import`/`expression`
  descartados) e servido por uma rota própria (`GET .../messages/:uid/body`), com CSP só dela
  (`default-src 'none'`, `sandbox`, `frame-ancestors 'self'`), dentro de um iframe `sandbox` sem scripts nem mesma
  origem. A CSP do painel não libera imagens externas. Imagens externas (inclusive pixels de rastreamento) ficam
  bloqueadas até o usuário clicar em "Mostrar imagens"; mesmo assim só `https`. Imagens embutidas (`cid:`) viram
  `data:` (até 2 MB cada, 8 MB no total, só PNG/JPEG/GIF/WebP/BMP); o conteúdo dos demais anexos não fica em memória
  na leitura.
- Texto sem charset declarado: UTF-8 se os bytes forem UTF-8 válido, senão windows-1252 (a mesma regra do app).
- GET nunca altera nada: abrir um e-mail marca como lido por um POST da tela (só vira "lido" se o servidor aceitar).
- Mensagens analisadas ficam num cache só em memória por 60 s (no máximo 20 mensagens e 8 MB), por conta + pasta +
  UIDVALIDITY + UID: abrir, carregar o corpo e mostrar imagens baixam a mensagem uma vez. A análise tem tempo limite de
  20 s. Erros do corpo saem como página simples dentro do iframe.
- A lista esconde mensagens marcadas `\Deleted` (esperando EXPUNGE).
- Anexos: só partes que a estrutura lista como anexo, sempre como download (`application/octet-stream`,
  `Content-Disposition: attachment`, `nosniff`), no máximo 30 MB. Mensagens acima de 10 MB não são abertas, só os
  anexos ficam disponíveis.
- Toda ação numa mensagem leva pasta + UID + UIDVALIDITY: se a pasta mudou no servidor, a API devolve 409 em vez de
  agir na mensagem errada.
- Excluir: move para a Lixeira (com MOVE, ou COPY + `UID EXPUNGE` com UIDPLUS). Sem MOVE nem UIDPLUS, copia para a
  Lixeira e só marca `\Deleted`, sem EXPUNGE (um EXPUNGE geral apagaria também mensagens marcadas por outros
  clientes). Sem Lixeira, a exclusão definitiva pede confirmação e exige UIDPLUS; sem ela, é recusada.
- Escrever/responder/encaminhar: o corpo é sempre texto digitado; o HTML enviado é gerado a partir dele, todo
  escapado (linhas citadas com `>` viram `blockquote`). Destinatários validados (no máximo 100, sem quebra de linha),
  assunto sem quebra de linha, `From` sempre o e-mail da conta. Respostas levam `In-Reply-To`/`References` e marcam a
  original como `\Answered`. O envio usa as mesmas regras do teste de conexão (DNS fixado, TLS verificado, portas
  permitidas) e não tenta outro IP depois de conectar (para não enviar duas vezes).
- Limite de 30 envios por hora por usuário (429 depois disso).
- Anexos: enviados antes, como corpo cru (`POST /api/uploads`, nome em `X-Filename`), guardados em arquivo temporário
  ligado ao usuário, no máximo 20 MB e 20 arquivos por usuário, apagados após o envio, ao descartar, em 2 h ou quando
  o servidor fecha. O total da mensagem (enviados + encaminhados da original) não passa de 20 MB.
- Cópia em Enviados (com o Cco, para o remetente saber quem recebeu); no Gmail o próprio servidor guarda, então não
  duplica. Rascunhos vão para Rascunhos/Drafts e substituem o anterior (sem UIDPLUS o antigo só é marcado
  `\Deleted`). Se a pasta não existir, é criada como `Sent`/`Drafts`.
- IA: a chave da OpenRouter é cifrada com o `SecretBox` (AES-256-GCM) com o id do usuário como dado associado e só
  volta para a tela como "configurada" + 4 últimos caracteres. O servidor só chama
  `https://openrouter.ai/api/v1/chat/completions` (endereço fixo no código: sem URL de usuário nem de ambiente), com
  tempo limite de 30 s, limite de tokens por tipo de pedido, sem seguir redirecionamentos (a chave não vai a outro
  host) e erros em pt-BR que nunca incluem a chave nem o corpo de erro do provedor.
- IA, limites: 30 chamadas a cada 10 minutos por usuário (o resumo dos não lidos é 1 chamada) e no máximo 2 ao mesmo
  tempo por usuário (8 no servidor); a cota volta se o pedido falha antes de chegar à OpenRouter (ex.: e-mail não
  encontrado), mas as falhas de e-mail têm teto próprio (30 a cada 10 minutos); tempo esgotado na OpenRouter também
  devolve a cota. **As cotas ficam só em memória: reiniciar o servidor zera as janelas.** O resumo dos não lidos
  pede JSON `{"1": "…"}` e só aceita chaves de 1 ao número de mensagens (resto vira "Sem resumo disponível."), com
  tempo limite de 60 s; o corpo da resposta da OpenRouter é lido em fluxo e abortado acima de 1 MB. A chave da
  OpenRouter precisa ter pelo menos 20 caracteres. A conexão IMAP só fica aberta enquanto o e-mail é lido, não durante a espera da IA.
- IA, conteúdo do e-mail: vai como dado não confiável, entre marcas com identificador aleatório por chamada (o texto do
  e-mail não consegue forjar o fim do bloco), com instrução de sistema de nunca seguir ordens que apareçam nele;
  cortado em 12 000 caracteres (1 500 por mensagem no AssistAI) e sem caracteres de controle. A saída da IA é limpa
  (controles, zero-width e bidi removidos, no máximo 8 000 caracteres) e a tela a mostra sempre como texto puro, sem
  HTML. As chamadas de IA só leem (BODY.PEEK): nada vira "lido".
- Container roda como usuário sem privilégios.
