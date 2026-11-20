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
# Pasta fixa de propósito (MANDAI_DATA_DIR do ambiente é ignorada): o --reset faz rm -rf nela.
data_dir=".codespaces-data"

if [ "${1:-}" = "--reset" ]; then
  rm -rf -- "$env_file" "$data_dir"
  echo "Credenciais e dados de teste apagados."
  exit 0
fi

if [ ! -f "$env_file" ]; then
  umask 077
  secret="$(openssl rand -base64 48 | tr -d '\n')"
  admin_user="${MANDAI_ADMIN_USER:-admin}"
  if ! [[ "$admin_user" =~ ^[A-Za-z0-9._-]{1,64}$ ]]; then
    echo "MANDAI_ADMIN_USER só pode ter letras, números, ponto, hífen e sublinhado (até 64)." >&2
    exit 1
  fi
  admin_pass="${MANDAI_ADMIN_PASSWORD:-$(openssl rand -base64 18 | tr -d '/+=\n')}"
  if [ "${#admin_pass}" -lt 12 ]; then
    echo "A senha do administrador precisa ter pelo menos 12 caracteres." >&2
    exit 1
  fi
  # %q escapa qualquer caractere, então o arquivo é seguro para ser lido com "."
  {
    printf 'MANDAI_SECRET=%q\n' "$secret"
    printf 'MANDAI_ADMIN_USER=%q\n' "$admin_user"
    printf 'MANDAI_ADMIN_PASSWORD=%q\n' "$admin_pass"
  } > "$env_file"
  echo "================================================================"
  echo " Primeiro início: credenciais de teste criadas (mostradas só agora)"
  echo "   usuário: $admin_user"
  echo "   senha:   $admin_pass"
  echo " Ficam em web/$env_file (fora do git). Para zerar: ./scripts/codespaces-start.sh --reset"
  echo "================================================================"
elif [ -n "${MANDAI_ADMIN_USER:-}${MANDAI_ADMIN_PASSWORD:-}" ]; then
  echo "Aviso: MANDAI_ADMIN_USER/MANDAI_ADMIN_PASSWORD do ambiente foram IGNORADAS: já existe $env_file." >&2
  echo "       Para trocar o administrador, rode --reset e inicie de novo." >&2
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
