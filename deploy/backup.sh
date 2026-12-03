#!/usr/bin/env bash
# Genera un backup de la base del despliegue en backups/blvalidator-AAAAMMDD-HHMMSS.dump.
# Uso (desde la raíz del proyecto): deploy/backup.sh [archivo-env]   (por defecto .env.prod)
# Después de un backup exitoso borra los dumps con más de BACKUP_RETENTION_DAYS días (por defecto 14).
set -euo pipefail

ENV_FILE="${1:-.env.prod}"
RETENTION_DAYS="${BACKUP_RETENTION_DAYS:-14}"
# Con 0 se borraría hasta el backup recién hecho.
if ! [[ "$RETENTION_DAYS" =~ ^[1-9][0-9]*$ ]]; then
  echo "BACKUP_RETENTION_DAYS debe ser un entero mayor o igual a 1 (recibido: '$RETENTION_DAYS')." >&2
  exit 1
fi
COMPOSE=(docker compose --env-file "$ENV_FILE" -f compose.prod.yaml)

mkdir -p backups
target="backups/blvalidator-$(date +%Y%m%d-%H%M%S).dump"

# pg_dump corre dentro del contenedor de la base: no hace falta exponer el puerto ni instalar el cliente.
# -Fc es el formato propio de PostgreSQL: comprimido y restaurable tabla por tabla con pg_restore.
# Se escribe en un .partial y se renombra al final: un dump fallido nunca deja un .dump a medias ni pisa
# uno bueno. El comando va dentro del if porque, con set -e, un fallo suelto cortaría el script sin limpiar.
partial="$target.partial"
if ! "${COMPOSE[@]}" exec -T db sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' > "$partial" \
    || [ ! -s "$partial" ]; then
  rm -f "$partial"
  echo "El backup falló o quedó vacío: revisá que el servicio db esté corriendo." >&2
  exit 1
fi
mv "$partial" "$target"
echo "Backup creado: $target ($(du -h "$target" | cut -f1))"

# Recién ahora, con un backup sano asegurado, se borran los viejos. Si el dump falló, el script ya terminó.
find backups -maxdepth 1 -name 'blvalidator-*.dump' -mmin +$((RETENTION_DAYS * 1440)) -print -delete \
  | sed 's/^/Backup vencido borrado: /'
