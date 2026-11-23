# MandAI Web — guia de migração para a VPS

Passo a passo para colocar o MandAI Web (pasta `web/`) numa VPS Ubuntu 24.04 com Docker Compose, Caddy e HTTPS
automático. Plano geral em [`plano-web.md`](plano-web.md); segurança em [`web/SECURITY.md`](../../web/SECURITY.md).

Nada deste guia foi executado numa VPS real: o Docker não existe no ambiente de desenvolvimento. O CI constrói a
imagem e roda um teste de fumaça, mas o fluxo com domínio, Caddy e certificado só é conferido na primeira instalação.
Siga o roteiro e anote o que divergir.

## 1. Lista de verificação antes de começar

- [ ] A VPS é Ubuntu 24.04, com pelo menos 1 vCPU, 1 GB de RAM (2 GB é mais confortável) e 10 GB de disco.
- [ ] Você tem acesso SSH com chave (não só senha) e um usuário com `sudo`.
- [ ] Você tem um domínio ou subdomínio (ex.: `mail.suaempresa.com.br`) e acesso ao painel de DNS dele.
- [ ] As portas 80 e 443 da VPS estão livres (nenhum Apache, Nginx ou outro serviço usando).
- [ ] O provedor da VPS não bloqueia a saída nas portas 993 (IMAP) e 465/587 (SMTP). Alguns bloqueiam a 25, e o
  MandAI Web não depende dela.
- [ ] Um gerenciador de senhas para guardar `MANDAI_SECRET` e a senha do administrador **fora da VPS**.
- [ ] Um lugar fora da VPS para os backups (outro servidor, bucket, ou o seu computador).
- [ ] Os testes no Codespaces (README de `web/`) passaram com pelo menos uma conta real.

## 2. DNS

1. No painel do domínio, crie um registro `A` do subdomínio apontando para o IPv4 da VPS (e `AAAA` para o IPv6, se
   usar).
2. Não ative proxy de CDN (nuvem laranja do Cloudflare) até o primeiro certificado sair: o Caddy usa o desafio
   HTTP na porta 80.
3. Confira a propagação antes de subir: `dig +short mail.suaempresa.com.br` deve mostrar o IP da VPS.
4. Se existir um registro `CAA` no domínio, ele precisa permitir `letsencrypt.org`.

## 3. Preparar a VPS

Entre por SSH e atualize o sistema:

```sh
sudo apt update && sudo apt upgrade -y
sudo apt install -y ufw ca-certificates curl git openssl gzip
```

Firewall: libere SSH **antes** de ligar, para não se trancar fora.

```sh
sudo ufw default deny incoming
sudo ufw default allow outgoing
sudo ufw allow 22/tcp
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw allow 443/udp
sudo ufw enable
sudo ufw status verbose
```

A porta 443/udp é do HTTP/3 (o compose já a publica). Nota: portas publicadas pelo Docker passam por cima das regras
do `ufw`. Como o compose só publica 80 e 443, isso não abre nada extra; não publique outras portas.

Instale o Docker Engine pelo repositório oficial (`docker-ce`). Não use o pacote `docker.io` do Ubuntu: ele é mais
antigo e o Compose dele pode ser anterior à 2.24, que este guia exige (por causa do `!reset` do caminho B):

```sh
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" | sudo tee /etc/apt/sources.list.d/docker.list > /dev/null
sudo apt update
sudo apt install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo systemctl enable --now docker
sudo docker run --rm hello-world
```

Se preferir não usar `sudo` com o Docker, adicione seu usuário ao grupo `docker`
(`sudo usermod -aG docker $USER`, sair e entrar de novo). Esse grupo equivale a ter root na máquina; só faça com um
usuário de confiança.

## 4. Obter o código

Há dois caminhos. Escolha um.

### Caminho A: clonar o repositório e construir na VPS

```sh
sudo mkdir -p /opt/mandai && sudo chown "$USER": /opt/mandai
git clone https://github.com/carlosrofarina-ui/Thunderbird010w.git /opt/mandai
cd /opt/mandai/web
```

O repositório é privado: use um token de acesso só leitura (fine-grained, só este repositório, permissão
"Contents: read") ou uma chave de deploy somente leitura. Não deixe o token no histórico do shell.

Para usar uma versão específica em vez do `develop`, faça `git checkout <tag ou commit>` depois do clone.

### Caminho B: usar a imagem pronta do CI (sem compilar na VPS)

A cada push no `develop`, o CI publica o artefato `mandai-web-image-<número>` com a imagem em `.tar.gz`.

1. No GitHub, abra a execução do workflow "Fork - MandAI Web", baixe o artefato (vem num `.zip` com
   `mandai-web-image.tar.gz` dentro) e copie para a VPS com `scp`.
2. Na VPS: `gunzip -c mandai-web-image.tar.gz | docker load`. Isso cria a imagem `mandai-web:ci`.
3. Ainda precisa da pasta `web/` (para `docker-compose.yml` e `Caddyfile`): clone como no caminho A, ou copie só esses
   dois arquivos e o `.env.example`.
4. Para o compose usar a imagem carregada em vez de construir, crie `docker-compose.override.yml` ao lado do
   `docker-compose.yml`:

   ```yaml
   services:
     mandai:
       image: mandai-web:ci
       build: !reset null
   ```

O artefato fica disponível por 7 dias. Para atualizar, repita os passos 1 a 2 e rode `docker compose up -d`.

## 5. Configurar o `.env`

Na pasta `web/` da VPS:

```sh
cp .env.example .env
chmod 600 .env
openssl rand -base64 48
```

Edite o `.env` (por exemplo com `nano .env`) e preencha:

- `MANDAI_DOMAIN`: o domínio do passo 2, sem `https://`.
- `MANDAI_SECRET`: a saída do `openssl rand -base64 48`. Copie também para o gerenciador de senhas agora. Sem esta
  chave, as senhas de e-mail e as chaves de IA guardadas no banco não podem ser lidas, nem com o backup.
- `MANDAI_ADMIN_USER` e `MANDAI_ADMIN_PASSWORD`: o primeiro administrador (senha com 12 ou mais caracteres). Só são
  usados no primeiro início, com o banco vazio.
- Não defina `MANDAI_COOKIE_SECURE`, `MANDAI_ALLOW_PRIVATE_MAIL_HOSTS` nem `MANDAI_ALLOW_INSECURE_MAIL`. Eles existem
  só para testes e enfraquecem a segurança.
- `MANDAI_TRUSTED_PROXY` já vem no `docker-compose.yml` como `172.30.42.0/24`, a sub-rede fixa do compose onde o
  Caddy fica. Não repita no `.env`. Se você mudar a sub-rede em `networks.mandai-net.ipam` (por conflito com uma rede
  que já existe), mude o valor de `MANDAI_TRUSTED_PROXY` para a mesma faixa. Se os dois não combinarem, o app passa a
  enxergar todos os visitantes como o IP do Caddy e o limite de tentativas de login deixa de distinguir pessoas.

## 6. Subir

```sh
cd /opt/mandai/web
docker compose up -d --build
docker compose ps
docker compose logs --tail=50 mandai caddy
```

No caminho B, use `docker compose up -d` (sem `--build`). O esperado:

- `mandai` aparece como `healthy` em até 30 segundos.
- O log do app mostra `Administrador "..." criado.` na primeira vez.
- O log do Caddy mostra o certificado sendo obtido para o seu domínio.

Depois do primeiro início, **apague a senha do administrador do `.env`** (deixe a linha vazia) e guarde-a no
gerenciador de senhas. Ela não é mais lida; só o hash fica no banco.

## 7. VPS que já tem Caddy/Nginx: só o app

Se a VPS já usa Caddy (ou Nginx) nas portas 80/443 para outros sites, **não** use o `docker-compose.yml`
completo: o Caddy dele tentaria ocupar portas que já estão em uso. Use o `docker-compose.shared-proxy.yml`, que
sobe só o contêiner `mandai`, publicado em `127.0.0.1:8094`, e acrescente um bloco novo ao proxy que já existe.

1. Confira que a porta está livre: `ss -ltn | grep :8094` não deve mostrar nada. Se estiver ocupada, pare e
   escolha outra porta de loopback; mude `ports` no compose e o `reverse_proxy` do bloco do proxy, e registre a
   escolha no PR/issue.
2. Obtenha o código e o `.env` como nas seções 4 e 5. Neste caminho a `MANDAI_DOMAIN` não é usada (quem atende
   pelo domínio é o proxy do host); `MANDAI_SECRET` e o primeiro administrador continuam obrigatórios.
3. Suba só o app:

   ```sh
   cd /opt/mandai/web
   docker compose -f docker-compose.shared-proxy.yml up -d --build
   docker compose -f docker-compose.shared-proxy.yml ps
   curl -fsS http://127.0.0.1:8094/api/health
   ```

   O `mandai` deve ficar `healthy` em até 30 segundos e o `curl` deve responder `{"status":"ok"}`.

4. O `MANDAI_TRUSTED_PROXY` já vem no compose como `172.30.43.1`: o gateway da rede `172.30.43.0/24` por onde o
   proxy do host chega ao contêiner. **Não repita no `.env`.** Se mudar a sub-rede em `networks.mandai-net.ipam`,
   mude o gateway em `MANDAI_TRUSTED_PROXY` para a mesma faixa; se os dois não combinarem, o limite de tentativas
   de login passa a ver todos os visitantes como o mesmo IP.

5. No proxy do host, use o bloco de [`web/deploy/Caddyfile.host-snippet`](../../web/deploy/Caddyfile.host-snippet):
   copie o bloco, troque `mandai.SEU-IP.sslip.io` pelo domínio de verdade e acrescente ao `/etc/caddy/Caddyfile`.
   Antes de recarregar, faça o backup e valide:

   ```sh
   sudo cp /etc/caddy/Caddyfile /etc/caddy/Caddyfile.bak-mandai-$(date +%Y%m%d-%H%M%S)
   sudo caddy validate --config /etc/caddy/Caddyfile
   sudo systemctl reload caddy
   ```

   No Nginx, o equivalente é um `server` com `proxy_pass http://127.0.0.1:8094;`, `proxy_set_header
   X-Forwarded-For $remote_addr;`, `client_max_body_size 30m;` e os mesmos cabeçalhos de segurança (HSTS,
   `X-Content-Type-Options`, `server_tokens off`).

6. Verifique o site novo e confirme que os sites que já estavam no proxy continuam respondendo:

   ```sh
   curl -sI https://<seu domínio>/ | grep -i -E "^HTTP|strict-transport"
   curl -fsS https://<seu domínio>/api/health
   curl -sI https://<um site que já existia>/ | head -1
   ```

   No login, o `Set-Cookie` da sessão deve sair com `Secure; HttpOnly`: o HTTPS termina no proxy, mas o app
   continua marcando o cookie como `Secure`.

### Reversão

Sem tocar nos dados:

```sh
sudo cp /etc/caddy/Caddyfile.bak-mandai-<data-hora> /etc/caddy/Caddyfile && sudo systemctl reload caddy
cd /opt/mandai/web && docker compose -f docker-compose.shared-proxy.yml down
```

O `down` (sem `-v`) mantém o volume do banco. **Nunca** use `down -v` numa instalação com dados: ele apaga o
`mandai.db` e as senhas de e-mail cifradas. Para remover de vez, faça backup antes (seções de backup e
atualização deste guia).

## 8. Primeiro login

1. Abra `https://mail.suaempresa.com.br`. O cadeado deve estar válido.
2. Entre com o administrador e **troque a senha** no botão "Segurança".
3. Em "Segurança" > Usuários, crie os acessos de outras pessoas, se houver.
4. Cadastre uma conta de e-mail (senha de app no Gmail/Outlook), abra um e-mail, envie um teste.
5. Em "Configurar IA", cole a chave da OpenRouter e teste o resumo.
6. Confira o cabeçalho: `curl -sI https://mail.suaempresa.com.br | grep -i strict-transport` deve mostrar o HSTS.

Se o certificado não sair: confira `dig`, as portas 80/443 no `ufw` e no firewall do provedor, e
`docker compose logs caddy`. O Let's Encrypt tem limite de tentativas por hora; corrija a causa antes de repetir.

## 9. Backups

O que precisa ser guardado: o banco (`mandai.db`, no volume `mandai-data`) **e** a `MANDAI_SECRET`. Uma coisa sem a
outra não restaura as senhas de e-mail.

O script `web/scripts/backup.sh` usa a API de backup online do SQLite dentro do contêiner: não precisa de `sqlite3`
no host, não para o app, confere o arquivo (`integrity_check`) e grava `mandai-<data>.db.gz` em `web/backups/`
(permissão 600), apagando os de mais de 14 dias.

Teste à mão primeiro:

```sh
cd /opt/mandai/web
./scripts/backup.sh
ls -l backups/
```

Rode o script à mão uma vez antes (ele cria `backups/`; o cron precisa da pasta para gravar o log). Agende no cron do seu usuário (`crontab -e`), todo dia às 03:17:

```sh
17 3 * * * cd /opt/mandai/web && ./scripts/backup.sh >> backups/backup.log 2>&1
```

Cópia fora da VPS (obrigatória: backup no mesmo disco não protege contra perda da VPS). Exemplo com `rsync` para outro
servidor, uma hora depois do backup, **sem** `--delete`:

```sh
17 4 * * * rsync -a /opt/mandai/web/backups/ usuario@outro-servidor:/backups/mandai/
```

Não use `--delete`, `rclone sync` nem espelho que apague: se a VPS for comprometida ou o diretório local ficar vazio
por engano, a cópia remota também seria apagada. Prefira `rclone copy`, ou um destino com versionamento/retenção
(bucket com versionamento, snapshots). Apague cópias antigas no destino por uma regra de retenção própria dele.
Alternativas: `rclone copy` para um bucket (S3, Backblaze, Drive) ou `scp` agendado no seu computador. **Nunca guarde o backup e a `MANDAI_SECRET` no mesmo destino**: juntos, quem os obtiver lê as senhas de e-mail. O arquivo de backup
não contém a `MANDAI_SECRET`, mas contém as senhas de e-mail cifradas e o hash das senhas do painel: trate-o como
sensível e, se for para a nuvem, use um destino privado (ou cifre antes, por exemplo com `age`).

### Teste de restauração (faça antes de confiar no backup)

Num ambiente de teste (o Codespaces serve, ou a própria VPS no primeiro dia, antes de ter dados):

1. Rode `./scripts/backup.sh` e anote o arquivo gerado.
2. Crie um usuário de teste pelo painel, para ter algo a perder.
3. Rode `./scripts/restore.sh backups/mandai-<data>.db.gz`. Ele mostra o que fará e pede que você digite
   `RESTAURAR`. Ele confere o arquivo, para o app, troca o banco (o atual fica no volume como
   `mandai.db.antes-da-restauracao-<data>`), sobe o app e testa o `/api/health`.
4. Entre no painel e confirme que o usuário de teste sumiu e que as contas de e-mail abrem.

Depois de validar, apague os `mandai.db.antes-da-restauracao-*` que ficaram no volume (têm dados antigos, inclusive
senhas de e-mail cifradas): `docker compose run --rm --no-deps mandai sh -c 'rm -f /data/mandai.db.antes-da-restauracao-*'`
(ou, se o contêiner estiver parado, `docker compose run --rm --no-deps --entrypoint sh mandai -c '...'`).
Sobras de execuções interrompidas (`*.novo`, `*.parcial`, `.tmp-mandai-*`) são limpas pelo próprio script depois de 1 hora.
A restauração também **encerra todas as sessões** (apaga a tabela `sessions`): todos entram de novo, mesmo que o backup
tenha sido feito com sessões abertas ou depois de um vazamento.

Se a restauração falhar na conferência do arquivo, o banco atual não é alterado e o app volta a subir.

Para restaurar numa VPS nova: instale tudo (seções 3 a 6), mas use a **mesma** `MANDAI_SECRET` (e `MANDAI_SECRET_ID`)
do `.env` antigo, rode `docker compose up -d`, copie o backup e use o `restore.sh`. Com outra chave, o login do painel
funciona, mas as senhas de e-mail e de IA precisam ser digitadas de novo.

## 10. Atualizações

Antes de atualizar, faça um backup (`./scripts/backup.sh`) e anote a versão atual:
`git rev-parse --short HEAD` (caminho A) ou o nome do artefato (caminho B).

Caminho A:

```sh
cd /opt/mandai/web
./scripts/backup.sh
git pull --ff-only
docker compose build --pull
docker compose up -d
docker compose logs --tail=50 mandai
docker image prune -f
```

Caminho B: carregue a imagem nova (seção 4) e rode `docker compose up -d`.

As migrações do banco rodam sozinhas na partida e só acrescentam tabelas ou colunas; veja no log se o app subiu sem
erro e se está `healthy` (`docker compose ps`). Confira também o login e a abertura de um e-mail.

## 11. Plano de reversão

Se a versão nova não sobe ou se comporta mal:

1. Volte o código: `git checkout <versão anterior>` e rode `docker compose build && docker compose up -d` (caminho A).
   No caminho B, o `build` está desligado pelo override: carregue a imagem anterior (`docker load`) e rode apenas
   `docker compose up -d`; guarde a imagem da versão anterior antes de carregar a nova (`docker tag mandai-web:ci mandai-web:anterior`, e depois `docker tag mandai-web:anterior mandai-web:ci` para voltar).
2. Se a versão nova já aplicou migrações e a anterior não abre o banco, restaure o backup feito antes da atualização:
   `./scripts/restore.sh backups/<arquivo anterior à atualização>`. Os dados recebidos depois do backup (contas
   cadastradas, configurações) se perdem; os e-mails em si ficam nos servidores de e-mail, não aqui.
3. Se o problema for só a configuração, corrija o `.env` e rode `docker compose up -d` (ele recria o contêiner).
4. Se a migração para a VPS inteira falhar, nada se perde: o Codespaces e o app Android continuam funcionando, e as
   contas de e-mail nunca saíram dos provedores.

## 12. Rotação da chave mestra

Use ao trocar de VPS, periodicamente ou se a chave vazar. O procedimento completo (com simulação `--dry-run`, tudo
numa transação e sem imprimir segredos) está em [`web/SECURITY.md`](../../web/SECURITY.md), seção "Rotação da chave
mestra". Faça um backup antes e guarde a chave nova fora da VPS.

## 13. Monitoramento, logs e fail2ban

- **Saúde**: o app responde `GET /api/health`. O contêiner tem healthcheck (`docker compose ps` mostra `healthy`).
  Para alerta externo, use um monitor gratuito (UptimeRobot, Healthchecks.io ou similar) apontando para
  `https://mail.suaempresa.com.br/api/health` e avisando por e-mail ou celular.
- **Backup**: o mesmo serviço (Healthchecks.io) pode receber um `curl` ao fim do `backup.sh` no cron, avisando se o
  backup parar de rodar. Exemplo no cron: `... && ./scripts/backup.sh && curl -fsS -m 10 https://hc-ping.com/<id> > /dev/null`.
- **Trilha de segurança**: botão "Segurança" (só admin) mostra logins, falhas, bloqueios e trocas de senha.
- **Logs do Docker**: o padrão (`json-file`) cresce sem limite. Limite globalmente em `/etc/docker/daemon.json`:

  ```json
  {
    "log-driver": "json-file",
    "log-opts": { "max-size": "10m", "max-file": "5" }
  }
  ```

  Depois: `sudo systemctl restart docker` e `docker compose up -d --force-recreate`. O app não registra pedidos, só
  eventos de segurança e erros internos.

- **Disco**: `df -h` e `docker system df` de vez em quando; `docker image prune -f` depois das atualizações.

- **Atualizações do sistema**: `sudo apt install -y unattended-upgrades` e `sudo dpkg-reconfigure -plow unattended-upgrades`.

- **fail2ban (opcional)**: protege o SSH contra tentativas em massa. `sudo apt install -y fail2ban` já ativa a proteção
  do `sshd` com o padrão da distribuição. O login do MandAI Web já tem o próprio limite de tentativas e atraso, então
  não é preciso fail2ban para ele.

- **SSH**: desative login por senha (`PasswordAuthentication no` em `/etc/ssh/sshd_config.d/`) depois de confirmar que
  a chave funciona, e não use `root` direto.

## 14. Dados do teste no Codespaces

Não migre. A instância do Codespaces é só para teste, com credenciais e banco descartáveis. Na VPS a instalação é
nova: administrador novo, `MANDAI_SECRET` nova e contas de e-mail cadastradas de novo (senhas de app). Apague o
Codespaces depois do teste (README de `web/`).

## 15. Desinstalar

Para tirar o MandAI Web da VPS:

1. Faça um último backup, se quiser guardar os dados.
2. `cd /opt/mandai/web && docker compose down` (mantém os dados) ou `docker compose down -v` (**apaga** o banco e os
   certificados).
3. `docker image rm mandai-web:ci` (ou as imagens listadas por `docker images`) e `docker image prune -f`.
4. Apague a pasta: `sudo rm -rf /opt/mandai`, os backups em `web/backups/` e as cópias fora da VPS.
5. Remova o registro DNS e as regras do `ufw` (`sudo ufw delete allow 80/tcp`, e o mesmo para 443/tcp e 443/udp).
6. Nos provedores de e-mail, revogue as senhas de app criadas para o MandAI Web e, na OpenRouter, a chave usada.
7. Remova o cron (`crontab -e`).

