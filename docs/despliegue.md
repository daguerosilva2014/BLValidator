# Despliegue

`compose.prod.yaml` levanta el sistema completo: PostgreSQL, el backend y Caddy, que sirve el frontend, reenvía `/api` al backend y resuelve HTTPS. Solo Caddy publica puertos. Los motivos están en el [ADR 0006](adr/0006-despliegue-con-docker-compose-y-caddy.md).

## En local

```bash
cp .env.prod.example .env.prod
```

Completá en `.env.prod` `DB_PASSWORD`, `JWT_SECRET`, `MAILBOX_ENCRYPTION_PASSWORD` y `MAILBOX_ENCRYPTION_SALT`. El archivo indica cómo generar cada valor. Después:

```bash
docker compose --env-file .env.prod -f compose.prod.yaml up -d --build
```

Abrí `https://localhost` y aceptá el certificado, que emite la CA local de Caddy.

Si los puertos 80 o 443 están ocupados, cambiá `HTTP_PORT` y `HTTPS_PORT`, y agregá el puerto a `FRONTEND_URL` (por ejemplo, `https://localhost:8443`). En ese caso entrá directo por HTTPS.

## En un servidor

1. Instalá Docker y cloná el repositorio.
2. Apuntá un registro DNS de tu dominio a la IP del servidor y abrí los puertos 80 y 443.
3. En `.env.prod`, definí `SITE_ADDRESS=tu.dominio.com` y `FRONTEND_URL=https://tu.dominio.com`.
4. Definí `SPRING_PROFILES_ACTIVE=prod` y configurá el correo, como se indica abajo.
5. Levantá el sistema con el mismo comando.

Caddy obtiene y renueva el certificado de Let's Encrypt.

## Correo del sistema

| Perfil | Enlaces de alta, invitación y recuperación |
|---|---|
| `demo` (por defecto) | Se escriben en el log: `docker compose --env-file .env.prod -f compose.prod.yaml logs backend \| grep DEMO` |
| `prod` | Se envían por correo |

El perfil `demo` no es apto para usuarios reales, porque los enlaces quedan en el log.

Con `prod` hacen falta `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD` y `MAIL_FROM`. El servidor tiene que ofrecer STARTTLS (puerto 587). Gmail y Outlook piden una contraseña de aplicación.

## Operación

| Tarea | Comando |
|---|---|
| Ver el estado | `docker compose --env-file .env.prod -f compose.prod.yaml ps` |
| Ver los logs | `docker compose --env-file .env.prod -f compose.prod.yaml logs -f backend` |
| Detener | `docker compose --env-file .env.prod -f compose.prod.yaml down` |

Agregar `-v` al último comando **borra la base y los certificados**.

## Backups

```bash
deploy/backup.sh                          # crea backups/blvalidator-AAAAMMDD-HHMMSS.dump
deploy/restore.sh backups/<archivo>.dump  # reemplaza TODOS los datos actuales
```

- Después de un backup exitoso se borran los de más de 14 días. El plazo se cambia con `BACKUP_RETENTION_DAYS`.
- La restauración pide una confirmación y detiene el backend mientras trabaja.

### Backup diario con systemd

```bash
sudo cp deploy/systemd/blvalidator-backup.* /etc/systemd/system/
sudo nano /etc/systemd/system/blvalidator-backup.service   # cambiá /opt/blvalidator por la carpeta del proyecto
sudo systemctl daemon-reload
sudo systemctl enable --now blvalidator-backup.timer
sudo systemctl start blvalidator-backup                    # prueba inmediata
journalctl -u blvalidator-backup                           # resultado
```

Corre todos los días a las 03:00. Si el servidor estaba apagado a esa hora, corre al arrancar.

### Qué guardar fuera del servidor

- **Los backups:** quedan en el mismo disco que la base. Copialos a otro equipo.
- **Las claves `MAILBOX_ENCRYPTION_*`:** los backups no las incluyen. Si se pierden, hay que volver a cargar las contraseñas de las casillas.
