#!/usr/bin/env bash
# Restaura um backup (.db ou .db.gz) feito pelo backup.sh no MandAI Web.
#
# Uso (na pasta web/ da VPS):   ./scripts/restore.sh <arquivo> [--sim]
# Sem --sim o script só mostra o que faria e pede confirmação digitada.
#
# O que acontece: confere o arquivo, PARA o app, troca o banco (o atual é mantido ao lado como
# mandai.db.antes-da-restauracao-<data>, dentro do volume), sobe o app de novo e testa /api/health.
# Sem a MANDAI_SECRET original no .env, as senhas de e-mail restauradas não abrem (o login do painel funciona).
set -euo pipefail

file="${1:-}"
confirm="${2:-}"
[ -n "$file" ] && [ -f "$file" ] || { echo "Uso: $0 <arquivo.db|arquivo.db.gz> [--sim]" >&2; exit 2; }
cd "$(dirname "$0")/.."
# Depois do cd, caminhos relativos do usuário precisam ser resolvidos antes.
file="$(realpath -- "$file" 2>/dev/null || echo "$file")"

reader=cat
case "$file" in *.gz) gzip -t "$file"; reader="gzip -dc" ;; esac

echo "Arquivo:  $file"
echo "Ação:     parar o app, trocar o banco do volume por este arquivo, subir o app."
echo "O banco atual será mantido como mandai.db.antes-da-restauracao-<data> no volume."
if [ "$confirm" != "--sim" ]; then
  printf 'Digite RESTAURAR para continuar: '
  read -r answer
  [ "$answer" = "RESTAURAR" ] || { echo "Cancelado."; exit 1; }
fi

echo "Parando o app..."
docker compose stop mandai

# O CLI confere o arquivo (integrity_check + tabela users) ANTES de mexer no banco atual.
# shellcheck disable=SC2086 # $reader é "cat" ou "gzip -dc", de propósito sem aspas
if ! $reader "$file" | docker compose run --rm --no-deps -T mandai node dist/server/cli/backup.js restore -; then
  echo "Restauração falhou; o banco atual não foi alterado. Subindo o app de novo." >&2
  docker compose up -d mandai
  exit 1
fi

echo "Subindo o app..."
docker compose up -d mandai
for _ in $(seq 1 30); do
  if docker compose exec -T mandai node -e "fetch('http://127.0.0.1:8080/api/health').then(r=>process.exit(r.ok?0:1)).catch(()=>process.exit(1))" 2>/dev/null; then
    echo "App saudável. Restauração concluída."
    exit 0
  fi
  sleep 2
done
echo "O app não ficou saudável em 60 s. Veja: docker compose logs --tail=100 mandai" >&2
exit 1
