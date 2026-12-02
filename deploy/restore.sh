#!/usr/bin/env bash
# Restaura un backup generado por deploy/backup.sh. REEMPLAZA los datos actuales de la base.
# Uso (desde la raíz del proyecto): deploy/restore.sh backups/blvalidator-....dump [archivo-env]
set -euo pipefail

DUMP="${1:?Indicá el archivo de backup, por ejemplo backups/blvalidator-20261202-101500.dump}"
ENV_FILE="${2:-.env.prod}"
COMPOSE=(docker compose --env-file "$ENV_FILE" -f compose.prod.yaml)

if [ ! -s "$DUMP" ]; then
  echo "No existe el archivo $DUMP o está vacío." >&2
  exit 1
fi

echo "Esto reemplaza TODOS los datos actuales de la base por los de $DUMP."
read -r -p "Escribí RESTAURAR para continuar: " answer
if [ "$answer" != "RESTAURAR" ]; then
  echo "Cancelado."
  exit 1
fi

# Sin backend no hay escrituras durante la restauración.
"${COMPOSE[@]}" stop backend
# --clean --if-exists borra cada objeto antes de recrearlo; --single-transaction hace todo o nada.
"${COMPOSE[@]}" exec -T db sh -c \
  'pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --clean --if-exists --no-owner --single-transaction' < "$DUMP"
"${COMPOSE[@]}" start backend
echo "Restauración terminada."
