# Segurança do MandAI Web (W7)

Revisão geral de segurança de `web/` (servidor, tela, Dockerfile, compose, Caddyfile, workflow). Esta página lista o que
foi **corrigido**, o que é **risco aceito** e como operar (rotação da chave, auditoria, sessões).

Verificação: tudo abaixo tem teste em `server/test/security.test.ts` (e `e2e/zz-seguranca.spec.ts` para a tela e a CSP),
exceto o que estiver marcado como "não verificado aqui".

## Corrigido

| Item | Antes | Agora |
| --- | --- | --- |
| Bloqueio de login | Só em memória: reiniciar o servidor zerava bloqueios e atraso. | Estado (IP, IP+usuário, atraso por usuário) gravado na tabela `login_limits` (migração 4) e recarregado ao iniciar. Mesmo comportamento e mesmos testes. |
| Sessão | Só prazo absoluto. | Prazo absoluto (`MANDAI_SESSION_TTL_HOURS`, 12 h) **e** inatividade (`MANDAI_SESSION_IDLE_MINUTES`, 120 min). Metadados (último uso, IP, navegador) em `session_meta`. |
| Sessões abertas | Sem lista. | `GET /api/sessions`, `DELETE /api/sessions/:id`, `POST /api/sessions/revoke-all` ("sair de todas as sessões"). O id público é um prefixo do hash do token; o token nunca sai do cookie. |
| Rotação de sessão | Login só apagava o cookie antigo. | Login e troca de senha emitem token e CSRF novos e apagam o anterior. |
| Logout | Aceitava pedido sem sessão. | Exige sessão (e CSRF). Sem sessão, limpa o cookie e responde 401. |
| Comparação de segredos | `timingSafeEqual` depois de checar o tamanho (vazava o tamanho). | Compara os SHA-256 dos dois valores (tamanho fixo). A sessão é buscada por hash do token (índice), sem comparação de texto. |
| Troca de senha | Não existia. | `POST /api/password`: exige a senha atual (mesmo limite de tentativas do login, Argon2id), aplica as regras de senha, encerra todas as outras sessões e rotaciona a atual. |
| Usuários | Só o admin inicial. | Admin cria (`POST /api/users`), lista e remove usuários (não a si mesmo). Regras de senha: 12+ caracteres, no mínimo 4 caracteres diferentes, sem conter o nome de usuário. Contas, chave de IA e sessões do usuário removido saem junto (`ON DELETE CASCADE`). |
| Auditoria | Não existia. | Tabela `audit_log` (migração 4), só admin (`GET /api/audit`), retenção de 90 dias, limpeza na partida e a cada hora. Eventos: login ok/falha, bloqueio, saída, sair de todas, sessão encerrada, troca de senha, usuário criado/removido, conta de e-mail adicionada/removida, chave de IA salva/removida, e-mail enviado. Nunca grava senha, chave, token, destinatário ou conteúdo. Nome de usuário só entra se o usuário existe (evita gravar uma senha digitada no campo errado). |
| Rotação da `MANDAI_SECRET` | Trocar a chave tornava as senhas ilegíveis. | Formato `v2:<id da chave>:...` (o `v1` antigo continua legível). Comando `rotateSecret` recifra senhas de e-mail e chaves de IA numa transação (veja abaixo). |
| CSP do painel | `style-src 'self' 'unsafe-inline'`. | `style-src 'self'` (a tela não usa estilo inline; o e2e confere que não há violações). A rota `/body` mantém a CSP própria da W4. |
| Cabeçalhos | `nosniff`, `Referrer-Policy`, `X-Frame-Options`, CSP. | Somados: `Permissions-Policy` (câmera, microfone, geolocalização etc. desligados), `Cross-Origin-Opener-Policy: same-origin`, `Cross-Origin-Resource-Policy: same-origin` (não aplicado à rota emoldurada do corpo, que tem `X-Frame-Options` próprio) e `Cache-Control: no-store` em toda a API. `/body` continua com `private, no-store` e a CSP da W4, inalteradas. |
| HSTS | `max-age` de 1 ano. | 2 anos, `includeSubDomains` (sem `preload`: decisão do dono). Caddy também limita o corpo a 30 MB. |
| Erros | Erros do Fastify (JSON malformado, 5xx) podiam devolver texto interno. | Manipulador único: 4xx devolvem só um código estável (`requisicao_invalida`, `corpo_grande`, `tipo_invalido`, `dados_invalidos`), 5xx devolvem `erro_interno` sem mensagem. 404 da API sempre `nao_encontrado`. |
| Validação | Corpo lido "na mão" nas rotas novas. | Rotas novas usam JSON schema (`additionalProperties: false`; o ajv não "limpa" campos extras em silêncio). As rotas antigas já validavam campo a campo (limites e tipos) e foram mantidas. A validação roda **depois** da checagem de sessão: sem sessão, só 401. |
| CSRF | Coberto no gancho global; sem teste de cobertura. | Teste que lista todas as rotas registradas e confirma: toda rota não-GET de `/api/` (exceto login) responde 401 sem sessão, 403 sem CSRF e 403 entre sites; todo GET de `/api/` (exceto `health`) responde 401 sem sessão. Uma rota nova que esquecer a proteção quebra o teste. |
| SSRF | Cobria IPv4/IPv6 privados, mapeados, NAT64, 6to4, Teredo. | Somados `192.88.99.0/24` (6to4 relay) e recusa de endereço IPv6 com escopo (`fe80::1%eth0`). Nomes numéricos (`2130706433`) só passam se o IP **resolvido** for público. Testes novos. |
| Temporários | Anexos apagados ao enviar, expirar ou fechar. | Também, na partida, pastas `mandai-anexos-*` órfãs (queda de energia/`kill -9`) com mais do dobro do prazo de validade. No compose `/tmp` é `tmpfs` (some ao reiniciar). |
| Logs | `logger: true` registrava cada pedido, com URL e query (buscas, ids). | Sem log de pedidos, cookies/autorização com `redact`. Só: uma linha por evento de segurança (`security`, `userId`, `ip`, sem nome, e-mail ou segredo) e erros internos (só nome/código do erro, sem mensagem nem pilha). |
| Contêiner | Usuário `node`, healthcheck. | Compose: `read_only`, `tmpfs` em `/tmp` (`noexec,nosuid,nodev`), `no-new-privileges`, `cap_drop: ALL` (Caddy só com `NET_BIND_SERVICE`), `pids_limit`, healthcheck, Caddy espera o app saudável. O smoke test do CI roda com os mesmos recursos. |
| Dependências | Versões já fixas; `npm audit --omit=dev --audit-level=high` já no CI. | Mantidos; somados `.github/dependabot.yml` (npm e Docker de `web/`, semanal, PRs agrupados) e um `npm audit` completo informativo no CI. `npm audit` local: 0 vulnerabilidades. |

## Riscos aceitos

- **Cookie sem prefixo `__Host-`**: o nome `mandai_session` é usado também em testes sem HTTPS. Mitigação: `HttpOnly`, `Secure` (padrão), `SameSite=Strict`, `Path=/`, sem `Domain`. Reavaliar se o painel dividir domínio com outros serviços.
- **CSP da rota `/body` mantém `style-src 'unsafe-inline'`**: o HTML do e-mail traz `style` inline e é isolado por `sandbox` sem `allow-same-origin`, sem script e com sanitização (W4).
- **Mensagem de erro de conexão IMAP/SMTP** (`userMessage`) diz ao usuário logado se o host foi recusado, não resolveu etc. É informação sobre o próprio cadastro dele, não sobre o servidor.
- **Contagem de bloqueio por usuário sem trava total**: de propósito, para ninguém trancar o admin de fora; vale o atraso progressivo e o limite por IP.
- **Trilha de auditoria no mesmo banco**: quem controla o servidor/banco pode editá-la. Não é à prova de adulteração; serve para o dono ver o que aconteceu. Para valor probatório, exporte para fora da VPS.
- **IP de sessão/auditoria depende do `MANDAI_TRUSTED_PROXY`**: fora do compose (sem proxy confiável), é o IP da conexão direta.
- **Reenvio idempotente de e-mail** pode gerar um segundo evento `mail_send` na trilha (o resultado em cache é devolvido, mas o evento é por resposta 2xx).
- **Limite do envio de anexos, IA e leitura** continuam em memória (por processo): reiniciar zera cotas de uso (não protege contra força bruta; só contra abuso/custo). Apenas o limite de login foi persistido.
- **Imagens base** (`node:22-bookworm-slim`, `caddy:2.10-alpine`) por tag, não por digest; o Dependabot (Docker) acompanha as tags.

## Rotação da chave mestra (`MANDAI_SECRET`)

Use quando a chave vazar, ao trocar de VPS ou periodicamente.

1. Faça backup do volume de dados (`/data/mandai.db`) e da chave atual.
2. Pare o app: `docker compose stop mandai`.
3. Gere a chave nova: `openssl rand -base64 48`. Escolha um id novo (ex.: `k2`; o atual é `k1` se você nunca definiu `MANDAI_SECRET_ID`).
4. Simule (não grava) e depois rode de verdade:

   ```sh
   docker compose run --rm --no-deps \
     -e MANDAI_SECRET_OLD="<chave atual>" -e MANDAI_SECRET_OLD_ID=k1 \
     -e MANDAI_SECRET_NEW="<chave nova>" -e MANDAI_SECRET_NEW_ID=k2 \
     mandai node dist/server/cli/rotateSecret.js --dry-run
   # igual, sem --dry-run, para aplicar
   ```

   (`npm run rotate-secret` faz o mesmo onde houver `npm` e a pasta `dist/`.)
5. Troque `MANDAI_SECRET` e `MANDAI_SECRET_ID` no `.env` pelos valores novos e suba: `docker compose up -d mandai`.

O comando faz tudo numa transação: se qualquer segredo não decifrar com a chave antiga, nada é alterado. Ele não imprime segredos.
Guarde a chave nova fora da VPS. Segredos antigos no formato `v1` são lidos normalmente e viram `v2` na rotação.

## Operação

- **Ver a trilha**: botão "Segurança" na tela (só admin) ou `GET /api/audit?limit=100&before=<id>`.
- **Trocar senha / ver e encerrar sessões / sair de todas**: botão "Segurança".
- **Criar usuários**: botão "Segurança" > Usuários (só admin).
- **Banco**: migração 4 só acrescenta tabelas (`login_limits`, `session_meta`, `audit_log`); nenhuma tabela existente muda.

## Não verificado neste ambiente

- Build de imagem Docker, `read_only`/`cap_drop` no compose e o smoke test endurecido (sem Docker aqui; o CI do PR roda o smoke test com `--read-only --cap-drop ALL`).
- Caddy (`request_body`, `header_up`, HSTS) e o fluxo real com HTTPS.
- Dependabot (só passa a valer depois do merge na branch padrão do repositório).
