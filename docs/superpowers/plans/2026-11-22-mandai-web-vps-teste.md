# MandAI Web na VPS compartilhada (endereço de teste) — Plano

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use `- [ ]`.

**Goal:** Colocar o MandAI Web (`web/` do repo `carlosrofarina-ui/Thunderbird010w`, branch `develop`) no ar em `https://mandai.38.49.216.109.sslip.io`, nesta VPS, atrás do Caddy que já roda no host.

**Architecture:** Só o contêiner `mandai` (sem o Caddy do compose) publicado em `127.0.0.1:8090`; o Caddy do host (`/etc/caddy/Caddyfile`) ganha um bloco `mandai.38.49.216.109.sslip.io` com `reverse_proxy 127.0.0.1:8090`. Troca para domínio próprio depois = trocar o nome do bloco.

**Tech Stack:** Docker Compose 2.40, Caddy do host, Node/Fastify/React (já existentes).

**Spec (design aprovado pelo dono em 2026-11-22):** rodar só o app; não usar o Caddy do compose (portas 80/443 já ocupadas pelo Caddy do host); mudanças no repo por PR para `develop`; mudanças na VPS reversíveis com backup.

## Global Constraints

- Nunca commitar `.env`, `MANDAI_SECRET` ou senhas. Segredos só em `/opt/mandai-web/.env` (chmod 600).
- Não alterar outros blocos do `/etc/caddy/Caddyfile`. Backup antes: `/etc/caddy/Caddyfile.bak-mandai-<AAAAMMDD-HHMMSS>`. `caddy validate` antes de `systemctl reload caddy`.
- Manter o endurecimento do serviço `mandai` (read_only, tmpfs, cap_drop ALL, no-new-privileges, healthcheck).
- Porta publicada só em loopback: `127.0.0.1:8090:8080`.
- `MANDAI_TRUSTED_PROXY` = gateway da rede fixa `172.30.43.0/24` → `172.30.43.1` (o Caddy do host chega ao contêiner pelo gateway da bridge).
- Não usar flags de produção inseguras (`MANDAI_ALLOW_*`, `MANDAI_COOKIE_SECURE=false`).

## Review Focus

1. Porta 8090 já ocupada no host → falhar cedo (`ss -ltn | grep :8090`) e relatar, não escolher outra sem avisar.
2. IP real nos limites de tentativa: login errado repetido deve bloquear pelo IP do visitante, não pelo do gateway.
3. Reload do Caddy derrubando os outros sites → validar antes e conferir 2 sites existentes depois.
4. Volume de dados perdido em `down` → nunca usar `down -v`.
5. Cookie de sessão sem `Secure` atrás do proxy → conferir `Set-Cookie` com `Secure; HttpOnly`.

---

### Task 1 (repo, PR para `develop`): compose para VPS compartilhada + guia

**Files:**
- Create: `web/docker-compose.shared-proxy.yml`
- Create: `web/deploy/Caddyfile.host-snippet` (bloco de exemplo com `{$MANDAI_DOMAIN}` substituído por placeholder `mandai.SEU-IP.sslip.io`, mesmos cabeçalhos/limites do `web/Caddyfile`, `reverse_proxy 127.0.0.1:8090` e `header_up X-Forwarded-For {remote_host}`)
- Modify: `docs/fork/web-vps.md` (nova seção "VPS que já tem Caddy/Nginx: só o app" com os passos e o rollback)
- Modify: `web/README.md` (uma linha apontando para a seção)

- [ ] Branch `feat/58-web-shared-proxy` a partir de `develop`; usar Codebase Memory para entender `web/` antes.
- [ ] Escrever o compose: só serviço `mandai` igual ao do `docker-compose.yml`, com `ports: ["127.0.0.1:8090:8080"]`, rede `mandai-net` com subnet `172.30.43.0/24`, `MANDAI_TRUSTED_PROXY: 172.30.43.1`, volume `mandai-data`.
- [ ] Verificar: `cd web && docker compose -f docker-compose.shared-proxy.yml config` sem erro (com `.env` de teste temporário, apagado depois).
- [ ] Verificar: `npm ci && npm run lint && npm run typecheck && npm test && npm run build` passam.
- [ ] Teste de fumaça local: subir o compose com `.env` temporário, `curl -fsS http://127.0.0.1:8090/api/health` → 200; `docker compose ... down` (sem `-v`) e apagar o `.env` temporário e o volume de teste.
- [ ] Commit, push, abrir PR para `develop` com título `PR-58 (W9): MandAI Web em VPS com proxy existente`. Não fazer merge.

### Task 2 (VPS, depois do merge do PR-58): instalar e publicar

- [ ] `ss -ltn | grep :8090` vazio; senão parar e relatar.
- [ ] Clonar `develop` em `/opt/mandai-web` (ou `git pull` se existir).
- [ ] Criar `/opt/mandai-web/web/.env` (chmod 600) com `MANDAI_SECRET=$(openssl rand -base64 48)` e o conteúdo de `/etc/mandai-web/admin.env` (já escrito pelo dono: `MANDAI_ADMIN_USER=carlos` e `MANDAI_ADMIN_PASSWORD`). Se esse arquivo não existir, parar e relatar. Não imprimir os valores no terminal nem no relatório; dizer só o caminho.
- [ ] `docker compose -f docker-compose.shared-proxy.yml up -d --build`; esperar healthcheck `healthy`.
- [ ] Backup do Caddyfile; adicionar o bloco `mandai.38.49.216.109.sslip.io`; `caddy validate --config /etc/caddy/Caddyfile`; `systemctl reload caddy`.
- [ ] Verificar: `curl -sI https://mandai.38.49.216.109.sslip.io/` → 200 com HSTS; `curl -fsS .../api/health` → ok; `curl -sI https://rakazo.38.49.216.109.sslip.io` e `https://orca.38.49.216.109.sslip.io` respondem como antes.
- [ ] Relatar: caminho do backup, comandos de rollback (`cp <backup> /etc/caddy/Caddyfile && systemctl reload caddy`; `docker compose -f docker-compose.shared-proxy.yml down`).
