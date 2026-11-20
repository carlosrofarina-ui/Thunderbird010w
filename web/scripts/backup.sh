#!/usr/bin/env bash
# Backup do banco do MandAI Web (SQLite, com o servidor ligado) em um arquivo .db.gz.
#
# Uso (na pasta web/ da VPS):   ./scripts/backup.sh [pasta-de-destino] [dias-de-retenção]
#   pasta-de-destino   padrão: web/backups (criada se não existir)
#   dias-de-retenção   padrão: 14 (apaga backups mais antigos que isso; 0 desliga a limpeza)
#
# Usa a API de backup online do SQLite (better-sqlite3) dentro do contêiner: não precisa do sqlite3 no host,
# não para o servidor e o resultado é conferido (integrity_check) antes de ser gravado.
# O backup NÃO contém a MANDAI_SECRET: guarde a chave separadamente (gerenciador de senhas), fora da VPS.
# Cron de exemplo (todo dia às 03:17):  17 3 * * * cd /opt/mandai/web && ./scripts/backup.sh >> backups/backup.log 2>&1
set -euo pipefail

keep_days="${2:-14}"
web_dir="$(cd "$(dirname "$0")/.." && pwd)"
# Caminhos dados pelo usuário valem a partir de onde ele rodou o script (resolvidos ANTES do cd).
# A pasta é criada antes, também para o cron poder gravar o log nela.
dest_dir="${1:-$web_dir/backups}"
umask 077
mkdir -p -- "$dest_dir"
dest_dir="$(realpath -e -- "$dest_dir")"
cd "$web_dir"

case "$keep_days" in
  '' | *[!0-9]*) echo "dias-de-retenção deve ser um número" >&2; exit 2 ;;
esac

stamp="$(date -u +%Y%m%dT%H%M%SZ)"
out="$dest_dir/mandai-$stamp.db.gz"
tmp="$out.parcial"
trap 'rm -f "$tmp"' EXIT

# -T: sem terminal (necessário no cron). O CLI escreve o banco conferido na saída padrão.
docker compose exec -T mandai node dist/server/cli/backup.js backup - | gzip -9 > "$tmp"

# Com pipefail, erro no CLI do contêiner ou no gzip já aborta o script. Confere que o gzip está íntegro e não vazio.
gzip -t "$tmp"
[ -s "$tmp" ] || { echo "backup vazio" >&2; exit 1; }
mv "$tmp" "$out"
echo "$(date -u +%FT%TZ) backup ok: $out ($(du -h "$out" | cut -f1))"

if [ "$keep_days" -gt 0 ]; then
  find "$dest_dir" -maxdepth 1 -name 'mandai-*.db.gz' -type f -mtime "+$keep_days" -print -delete
fi
# Sobras de execuções interrompidas (mais de 1 dia).
find "$dest_dir" -maxdepth 1 -name 'mandai-*.parcial' -type f -mtime +1 -delete
