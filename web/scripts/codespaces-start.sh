#!/usr/bin/env bash
# Inicia o MandAI Web no GitHub Codespaces (só para TESTE, nunca produção).
#
# Na primeira execução gera uma MANDAI_SECRET e uma senha de administrador aleatórias, grava em
# web/.codespaces.env (ignorado pelo git, permissão 600) e imprime a senha UMA vez. Nas próximas, só reaproveita.
# Para zerar tudo (apaga dados e credenciais de teste): ./scripts/codespaces-start.sh --reset
# Você pode definir MANDAI_ADMIN_USER / MANDAI_ADMIN_PASSWORD antes de rodar para escolher as suas.
set -euo pipefail

cd "$(dirname "$0")/.."
env_file=".codespaces.env"
data_dir="${MANDAI_DATA_DIR:-.codespaces-data}"

if [ "${1:-}" = "--reset" ]; then
  rm -rf -- "$env_file" "$data_dir"
  echo "Credenciais e dados de teste apagados."
  exit 0
fi

if [ ! -f "$env_file" ]; then
  umask 077
  secret="$(openssl rand -base64 48 | tr -d '\n')"
  admin_user="${MANDAI_ADMIN_USER:-admin}"
  admin_pass="${MANDAI_ADMIN_PASSWORD:-$(openssl rand -base64 18 | tr -d '/+=\n')}"
  if [ "${#admin_pass}" -lt 12 ]; then
    echo "A senha do administrador precisa ter pelo menos 12 caracteres." >&2
    exit 1
  fi
  {
    echo "MANDAI_SECRET=$secret"
    echo "MANDAI_ADMIN_USER=$admin_user"
    echo "MANDAI_ADMIN_PASSWORD=$admin_pass"
  } > "$env_file"
  echo "================================================================"
  echo " Primeiro início: credenciais de teste criadas (mostradas só agora)"
  echo "   usuário: $admin_user"
  echo "   senha:   $admin_pass"
  echo " Ficam em web/$env_file (fora do git). Para zerar: ./scripts/codespaces-start.sh --reset"
  echo "================================================================"
fi

set -a
# shellcheck disable=SC1090
. "./$env_file"
set +a

# O Codespaces encaminha a porta por HTTPS, mas o servidor fala HTTP aqui dentro; sem isto o cookie
# "Secure" não funcionaria atrás do preview. NUNCA use isto na VPS (lá o Caddy dá o HTTPS).
export MANDAI_COOKIE_SECURE=false
export MANDAI_DATA_DIR="$data_dir"
export PORT="${PORT:-8080}"
# MANDAI_ALLOW_PRIVATE_MAIL_HOSTS e MANDAI_ALLOW_INSECURE_MAIL ficam desligados de propósito:
# o teste com contas reais (Gmail, Outlook...) passa pelas mesmas proteções da produção.
unset MANDAI_ALLOW_PRIVATE_MAIL_HOSTS MANDAI_ALLOW_INSECURE_MAIL

if [ ! -f dist/server/main.js ]; then
  echo "Compilando (npm run build)..."
  npm run build
fi
exec node dist/server/main.js
