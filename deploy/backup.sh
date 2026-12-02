#!/usr/bin/env bash
# Genera un backup de la base del despliegue en backups/blvalidator-AAAAMMDD-HHMMSS.dump.
# Uso (desde la raíz del proyecto): deploy/backup.sh [archivo-env]   (por defecto .env.prod)
set -euo pipefail

ENV_FILE="${1:-.env.prod}"
COMPOSE=(docker compose --env-file "$ENV_FILE" -f compose.prod.yaml)

mkdir -p backups
target="backups/blvalidator-$(date +%Y%m%d-%H%M%S).dump"

# pg_dump corre dentro del contenedor de la base: no hace falta exponer el puerto ni instalar el cliente.
# -Fc es el formato propio de PostgreSQL: comprimido y restaurable tabla por tabla con pg_restore.
"${COMPOSE[@]}" exec -T db sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' > "$target"

# Un archivo vacío significa que el dump falló aunque el comando haya terminado.
if [ ! -s "$target" ]; then
  rm -f "$target"
  echo "El backup quedó vacío: revisá que el servicio db esté corriendo." >&2
  exit 1
fi
echo "Backup creado: $target ($(du -h "$target" | cut -f1))"
