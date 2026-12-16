# ADR 0006: Despliegue con Docker Compose y Caddy

**Estado:** aprobado (2026-12-02).

## Contexto

BLValidator solo corría en modo desarrollo: Vite, `mvn spring-boot:run` y el perfil `dev`. Para mostrarlo como un sistema real hace falta levantarlo con un solo comando, con HTTPS, la base persistente y backups que se puedan restaurar. El objetivo es una demo en un solo servidor, por ahora local.

## Decisión

- **Tres contenedores en `compose.prod.yaml`:**
  - `db`: PostgreSQL 16 con un volumen propio;
  - `backend`: el JAR sobre `eclipse-temurin:21-jre`, con usuario sin privilegios;
  - `web`: Caddy con el build de React.

  Solo `web` publica puertos (80 y 443). La base y el backend se comunican por la red interna de compose.
- **Caddy como único proxy:** sirve los archivos estáticos con un *fallback* a `index.html` para la SPA, reenvía `/api/*` al backend, limita el cuerpo a 21 MB, agrega headers de seguridad y obtiene los certificados solo. Con `SITE_ADDRESS=localhost` usa su CA local; con un dominio, Let's Encrypt.
- **Imágenes multi-stage:** Maven y Node solo existen en la etapa de compilación. El `pom.xml` y el `package-lock.json` se copian antes que el código, para que la capa de dependencias se reutilice. **Los tests no corren en el build de la imagen**: ya corren en la CI, y necesitarían Docker dentro de Docker por Testcontainers.
- **Perfil `demo`:** activa el notificador que escribe los enlaces de invitación y recuperación en el log, hasta que exista SMTP (resuelto en el [ADR 0008](0008-correo-saliente-despues-del-commit.md)).
- **`server.forward-headers-strategy: native`:** Tomcat toma la IP real de `X-Forwarded-For` solo si la conexión viene de un proxy con IP privada. Sin esto, el límite de intentos de login vería a todos con la IP de Caddy.
- **Backups con `pg_dump -Fc`** (`deploy/backup.sh`) y restauración con `pg_restore --clean --single-transaction` (`deploy/restore.sh`), que detiene el backend y pide confirmación explícita. El ciclo backup → borrado → restauración se probó de punta a punta.

## Alternativas consideradas

- **nginx para el frontend + Caddy para TLS:** dos proxies sin beneficio a esta escala.
- **nginx con certbot:** funciona, pero hay que configurar y renovar los certificados a mano o con otra tarea programada.
- **Una sola imagen con el frontend dentro del JAR** (Spring sirviendo `static/`): un contenedor menos, pero mezcla el ciclo de build de los dos proyectos y deja el TLS sin resolver.
- **Kubernetes o un PaaS:** desproporcionado para un servidor y una demo; agrega costo y conceptos que el proyecto no necesita.
- **Backups con snapshots del volumen:** dependen del proveedor y pueden copiar una base en mitad de una escritura; `pg_dump` genera un dump consistente y portable.

## Consecuencias

- `docker compose --env-file .env.prod -f compose.prod.yaml up -d --build` levanta todo. En un VPS solo cambian `SITE_ADDRESS` y `FRONTEND_URL`.
- Los enlaces de recuperación quedan en los logs del servidor: es aceptable para una demo y no para producción con usuarios reales.
- **No hay alta disponibilidad:** un solo servidor y una sola base.
- **El RPO depende de la frecuencia del backup:** con un backup diario se pueden perder hasta 24 horas de datos. Los backups tienen que copiarse fuera del servidor.
- Si se pierde el volumen `caddy_data`, Caddy vuelve a pedir certificados. Let's Encrypt tiene límites de emisión, así que no conviene borrarlo seguido.

## Actualización (2026-12-03): healthcheck del backend

El backend agrega **Spring Boot Actuator** y expone **solo** `/actuator/health`, sin detalles (`show-details: never`), en el mismo puerto 8080 y sin token. No sale de la red interna porque Caddy solo reenvía `/api/*`. `compose.prod.yaml` lo consulta con `curl` (incluido en `eclipse-temurin:21-jre`), y `web` espera a `service_healthy`. Se descartaron un controller propio con `SELECT 1` (reinventa lo estándar) y un puerto de gestión aparte (configuración extra sin beneficio, porque 8080 ya es interno). Limitación: Compose no reinicia contenedores `unhealthy`, solo los marca y ordena el arranque.

## Actualización (2026-12-03): backups programados

- **Programación:** un timer de systemd (`deploy/systemd/`) corre `deploy/backup.sh` todos los días a las 03:00, con `Persistent=true` para recuperar las ejecuciones perdidas.
- **Retención:** el script borra los dumps de más de `BACKUP_RETENTION_DAYS` días (14 por defecto), **solo después de un backup exitoso**.
- **Escritura segura:** el dump se escribe en un `.partial` y se renombra al terminar. Eso corrige un bug encontrado en la verificación: con `set -e`, un `pg_dump` fallido dejaba un `.dump` vacío y podía pisar uno bueno generado en el mismo segundo.
- **Alternativas descartadas:**
  - cron, que pierde las ejecuciones con el servidor apagado y no registra la salida;
  - un contenedor con `crond`, que duplicaría la lógica y quedaría encendido todo el día.
- **Pendiente:** automatizar la copia fuera del servidor.
