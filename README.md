# BLValidator

[![CI](https://github.com/daguerosilva2014/BLValidator/actions/workflows/ci.yml/badge.svg)](https://github.com/daguerosilva2014/BLValidator/actions/workflows/ci.yml)

Proyecto en desarrollo para validar Master Bills of Lading. Cada empresa se registra con su primer administrador, que confirma su email con un enlace por correo, e invita a su equipo; los datos de una empresa nunca son visibles para otra. Desde la interfaz web se configuran plantillas (campos esperados del Consignee y de Description of goods) y navieras (prefijo del número de BL), y se sube un BL en PDF: un modelo con visión (Gemini) lee el número y los campos, el backend los compara con la plantilla de la naviera y guarda el resultado y su historial en PostgreSQL.

**Limitaciones actuales:** los enlaces de alta, invitación y recuperación se envían por correo con el SMTP del sistema, una persona puede avisarle al remitente de un BL con errores desde el detalle del BL y un ADMIN ve el registro de auditoría de su empresa (de retención indefinida, por ahora), los resultados de cada BL se conservan sin plazo y solo los PDF se borran a los 7 días (decisión en el ADR 0012) y la lectura con Gemini todavía no se verificó con documentos reales.

## Ejecutar en desarrollo

Requisitos: Java 21, Maven, Docker y Node.js 26 (la versión está en `frontend/.nvmrc` y es la misma que usan la CI y la imagen Docker; el mínimo soportado es 22.12).

**1. Variables locales.** Crear un archivo `.env` en la raíz (está en `.gitignore`, nunca se sube):

```bash
GEMINI_API_KEY=tu-clave-de-google-ai-studio
DB_USERNAME=blvalidator
DB_PASSWORD=una-clave-local
DB_PORT=5432
DB_URL=jdbc:postgresql://localhost:5432/blvalidator
JWT_SECRET=una-clave-aleatoria-de-al-menos-32-bytes
FRONTEND_URL=http://localhost:5173
MAILBOX_ENCRYPTION_PASSWORD=otra-clave-aleatoria-de-al-menos-32-caracteres
MAILBOX_ENCRYPTION_SALT=una-sal-hexadecimal
```

`JWT_SECRET` firma las sesiones: generala con `openssl rand -base64 48` y no la compartas. Cambiarla invalida todas las sesiones abiertas.

`MAILBOX_ENCRYPTION_PASSWORD` y `MAILBOX_ENCRYPTION_SALT` cifran las contraseñas de las casillas IMAP (AES-256-GCM). Generalas con `openssl rand -base64 48` y `openssl rand -hex 16`. Sin ellas la aplicación no arranca. Si las perdés o las cambiás, las contraseñas guardadas ya no se pueden descifrar y hay que volver a cargarlas. Guardalas fuera del servidor: los backups de la base no las incluyen.

Fuera de los perfiles `dev` y `demo`, los enlaces de invitación y recuperación se envían por correo y hacen falta `SMTP_HOST`, `SMTP_PORT` (587 por defecto), `SMTP_USERNAME`, `SMTP_PASSWORD` y `MAIL_FROM` (el remitente, por ejemplo `BL Validator <no-reply@midominio.com>`). Solo se acepta STARTTLS: un servidor que no lo ofrece se rechaza. Gmail y Outlook piden una contraseña de aplicación. Sin `SMTP_HOST` o con un `MAIL_FROM` inválido, la aplicación no arranca. El correo sale después de confirmar la operación y en segundo plano: si el envío falla, queda en el log (sin el enlace) y la persona puede pedir otro.

Si el puerto 5432 ya lo usa otro PostgreSQL, cambiá `DB_PORT` y el puerto de `DB_URL` (por ejemplo, 5435). La contraseña se fija al crear el volumen la primera vez; si la cambiás después, hay que recrear el volumen (`docker compose down -v`, que **borra los datos**).

**2. Base de datos y backend** (en una terminal, desde la raíz):

```bash
set -a; source .env; set +a
docker compose up -d
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

El perfil `dev` activa el notificador de desarrollo, que escribe en el log los enlaces de invitación y recuperación de contraseña (`[SOLO DESARROLLO] ...`). Sin ese perfil se envían por correo, y la aplicación no inicia si falta la configuración SMTP. Flyway aplica las migraciones de `backend/src/main/resources/db/migration/`; Hibernate valida el esquema y no lo modifica.

**3. Frontend** (en otra terminal):

```bash
cd frontend
npm ci
npm run dev
```

Abrí la dirección que muestra Vite. En desarrollo, Vite reenvía `/api` al backend en `localhost:8080`, por lo que no hace falta configurar CORS.

**Prueba completa sugerida:** crear una empresa desde **Crear una empresa** y activarla con el enlace (en `dev`, aparece en el log del backend: "Alta de empresa para…"), crear una plantilla con al menos un campo con valor esperado, crear una naviera cuyo prefijo coincida con el número del BL de prueba, ir a **BL procesados**, subir el PDF y revisar el detalle por campo. Sin `GEMINI_API_KEY`, el BL queda en `ERROR` con la causa "Falló el servicio de lectura", lo que permite probar el flujo sin consumir la API.

**Revisión de un BL en `ERROR`:** desde el detalle se puede **Ver PDF**, **Reprocesar** (vuelve a leer el PDF guardado; por ejemplo, después de crear la naviera que faltaba o de configurar `GEMINI_API_KEY`) y, solo si el documento fue ilegible, **Aprobar manualmente** tras una confirmación. Cada acción agrega un intento al historial con su autor; los intentos anteriores no se modifican. No se pueden hacer dos reprocesos del mismo BL a la vez (el segundo recibe 409). El PDF se guarda en PostgreSQL y una tarea diaria (3:00) lo borra a los 7 días, configurable con `blvalidator.documents.retention`; después de eso el BL y sus resultados siguen visibles, pero ya no se puede ver ni reprocesar el documento.

**Buscar en el historial:** sobre la tabla de **BL procesados** se filtra por número (contiene), estado, origen (subido a mano o por correo) y rango de fechas; **Filtrar** aplica los filtros, que se mantienen al cambiar de página, y **Limpiar** los quita. Las fechas se interpretan en la zona horaria del navegador y el día "Hasta" se incluye completo.

**Usuarios y permisos:** el ADMIN invita usuarios desde **Usuarios**; la persona elige su contraseña con el enlace (en desarrollo, copialo del log del backend). Un `USER` puede ver todo, crear plantillas, editar sus campos y procesar BL; solo el `ADMIN` crea o edita navieras y administra usuarios. Las sesiones duran 8 horas; **Cerrar sesión en todos los dispositivos**, cambiar la contraseña o deshabilitar al usuario invalidan los tokens anteriores. Tras 5 ingresos fallidos para el mismo email e IP, el login responde 429 y recupera un intento cada 3 minutos. El límite se guarda en PostgreSQL (Bucket4j), así que un reinicio del backend no lo borra; para destrabarlo en desarrollo: `DELETE FROM rate_limit_buckets;`.

## Ejecutar como en producción (local)

`compose.prod.yaml` levanta el sistema completo en contenedores: PostgreSQL, el backend (perfil `demo` por defecto) y **Caddy**, que sirve el frontend compilado, reenvía `/api` al backend y hace HTTPS. Solo Caddy publica puertos; la base y el backend quedan en la red interna de Docker.

```bash
cp .env.prod.example .env.prod      # completá DB_PASSWORD y JWT_SECRET (los comandos están en el archivo)
docker compose --env-file .env.prod -f compose.prod.yaml up -d --build
```

Abrí `https://localhost`. Caddy usa un certificado de su propia CA local, así que el navegador lo va a advertir: aceptá la excepción. Si el 80 o el 443 están ocupados, cambiá `HTTP_PORT` y `HTTPS_PORT` (y agregá el puerto a `FRONTEND_URL`, por ejemplo `https://localhost:8443`). Con puertos distintos de 80/443, entrá directo por HTTPS: la redirección automática de HTTP apunta al 443.

- **Estado:** `docker compose --env-file .env.prod -f compose.prod.yaml ps` muestra el backend como `healthy` cuando responde su `/actuator/health`, que incluye la conexión a la base. Caddy recién arranca entonces. Ese endpoint solo es accesible dentro de la red de Docker.
- **Enlaces de invitación y recuperación:** con `SPRING_PROFILES_ACTIVE=demo`, en `docker compose --env-file .env.prod -f compose.prod.yaml logs backend | grep DEMO`. Con `SPRING_PROFILES_ACTIVE=prod` se envían por correo con las variables `SMTP_*` y `MAIL_FROM` de `.env.prod`.
- **Backup:** `deploy/backup.sh` genera `backups/blvalidator-AAAAMMDD-HHMMSS.dump` (formato de `pg_dump -Fc`). Después de un backup exitoso, borra los de más de 14 días; para cambiar el plazo usá `BACKUP_RETENTION_DAYS`. Si el backup falla, no borra nada.
- **Restauración:** `deploy/restore.sh backups/<archivo>.dump`. **Reemplaza todos los datos actuales**, por eso pide escribir `RESTAURAR`. Detiene el backend mientras restaura.
- **Bajar todo:** `docker compose --env-file .env.prod -f compose.prod.yaml down`. Con `-v` se **borran los datos** y los certificados.

**En un servidor (VPS):** instalá Docker, apuntá un registro DNS de tu dominio a la IP del servidor, abrí los puertos 80 y 443, y en `.env.prod` poné `SITE_ADDRESS=tu.dominio.com` y `FRONTEND_URL=https://tu.dominio.com`. Caddy pide y renueva el certificado de Let's Encrypt solo.

**Backup diario con systemd:** en `deploy/systemd/` hay un servicio y un timer que corren `backup.sh` todos los días a las 03:00. Si el servidor estaba apagado a esa hora, el backup corre al arrancar.

```bash
sudo cp deploy/systemd/blvalidator-backup.* /etc/systemd/system/
sudo nano /etc/systemd/system/blvalidator-backup.service   # cambiá /opt/blvalidator por la carpeta del proyecto
sudo systemctl daemon-reload
sudo systemctl enable --now blvalidator-backup.timer
sudo systemctl start blvalidator-backup        # probarlo ya, sin esperar a las 03:00
systemctl list-timers blvalidator-backup       # próxima ejecución
journalctl -u blvalidator-backup               # salida de cada backup
```

Los backups quedan en el mismo disco que la base: **copialos también fuera del servidor** (por ejemplo, con `rsync` o `rclone` a otro equipo o a un almacenamiento externo). Si se pierde el disco, se pierden los dos.

## Pruebas

- Backend: `cd backend && mvn test`. **Necesita Docker en ejecución:** Testcontainers levanta un PostgreSQL 16 temporal (no usa el de `compose.yaml` ni tus datos) y lo borra al terminar. Usa un lector simulado, así que no necesita clave de Gemini. Incluye pruebas de servicios, de concurrencia y de la API con MockMvc.
- Frontend: `cd frontend && npm test && npm run build`. Las pruebas simulan la API con un `fetch` falso.
- **CI:** GitHub Actions (`.github/workflows/ci.yml`) corre las dos suites en cada push y pull request a `master`.

### Contrato de la API y tipos del frontend

Los tipos de las respuestas de la API en el frontend se generan desde `frontend/openapi.json`, la especificación OpenAPI que genera el backend con springdoc (ADR 0016). Si cambiás un DTO:

1. Si un campo puede ser null, marcalo con `@Nullable` (`org.springframework.lang`). Sin la anotación, el contrato lo declara siempre presente y no null.
2. Regenerá el contrato: `cd backend && mvn test -Dtest=OpenApiContractTest -Dopenapi.update=true`.
3. Regenerá los tipos: `cd frontend && npm run generate:api`. No edites `src/api-schema.ts` a mano: `src/types.ts` les da nombre.

Si te olvidás de un paso, falla `OpenApiContractTest` o la CI. La especificación solo se genera en los tests: la aplicación no expone `/v3/api-docs`.

## API

Base `/api/v1`. Salvo las rutas públicas de `/auth`, todas requieren `Authorization: Bearer <token>`. Los errores siguen el estándar RFC 9457 (*Problem Details*): `Content-Type: application/problem+json` y un cuerpo `{ "type", "title", "status", "detail", "instance" }`, donde `detail` es el mensaje para la persona. Códigos: 400 (datos inválidos), 401 (sin sesión válida o credenciales incorrectas), 403 (rol insuficiente), 404 (inexistente o de otra empresa), 409 (conflicto), 413 (archivo de más de 20 MB) o 429 (demasiados intentos).

| Método y ruta | Uso |
|---|---|
| `POST /auth/register` | Pública: `{ companyName, email }`. Responde siempre 204. Si el email es nuevo, crea la empresa con su ADMIN y le envía un enlace (24 h) para elegir la contraseña; si ya tiene cuenta, le envía un aviso. En `dev` y `demo` el enlace aparece en el log. Una tarea diaria borra las empresas que nadie activó en 7 días (`blvalidator.registration.abandoned-after`) |
| `POST /auth/login` | Pública: iniciar sesión; devuelve `{ token, account }` |
| `POST /auth/password-recovery`, `POST /auth/password-reset` | Públicas: pedir enlace (siempre 204) / elegir contraseña con el enlace (también acepta invitaciones) |
| `GET /auth/me`, `POST /auth/logout-all` | Cuenta actual / invalidar todas las sesiones propias |
| `GET/POST /users`, `PUT /users/{id}/status` | Solo ADMIN: listar, invitar y habilitar o deshabilitar usuarios |
| `GET/POST /templates` | Listar plantillas con sus campos / crear plantilla |
| `POST /templates/{id}/fields` | Agregar campo |
| `PUT/DELETE /templates/{id}/fields/{fieldId}` | Editar / borrar campo |
| `GET/POST /carriers`, `PUT /carriers/{id}` | Listar navieras; crear y editar solo ADMIN |
| `GET/POST /mailboxes`, `PUT/DELETE /mailboxes/{id}` | Solo ADMIN: casillas IMAP (`name`, `host`, `port` = 993, `username`, `password`, `folder` = `INBOX`) y, opcional, su SMTP para avisar al remitente (`smtpHost`, `smtpPort` = 465; mismas credenciales). Solo IMAPS y SMTPS (TLS desde el inicio). La contraseña se guarda cifrada y nunca se devuelve; en `PUT`, si se omite, se conserva. 409 si la casilla (servidor, usuario y carpeta) ya existe |
| `POST /mailboxes/{id}/connection-test` | Solo ADMIN: prueba la conexión y la carpeta, y el SMTP si está configurado. Siempre 200 con `{ success, message }`; el mensaje no incluye datos sensibles. Rechaza servidores con direcciones internas |

**Ingesta por correo.** En la interfaz, un ADMIN gestiona las casillas en **Configuración → Casillas**: alta, edición, prueba de conexión y el resultado del último sondeo. Los BL que llegaron por correo se ven en el historial con un ícono de sobre y "recibido por correo de …".
 Cada 2 minutos (`blvalidator.mailbox.poll-interval`), el backend revisa cada casilla. Toma los correos **no leídos** recibidos después de dar de alta la casilla (según la fecha del servidor, `INTERNALDATE`), como máximo 20 por ciclo, y procesa cada adjunto PDF de hasta 20 MB como un BL independiente, sin autor en el historial. El correo se marca como leído solo cuando todos sus PDF quedaron registrados; los correos sin PDF quedan sin leer. Un adjunto ya ingresado (mismo Message-ID y mismo contenido) no se vuelve a procesar aunque se marque el correo como no leído. `GET /mailboxes` devuelve `lastCheckedAt` y `lastError` (nulo si el último sondeo salió bien). Ojo: un correo que una persona lee antes que el sistema ya no se procesa.
| `POST /processed-bls` | Subir un PDF (multipart, campo `file`) y procesarlo |
| `GET /processed-bls?page=0&size=20` | Historial paginado: el último intento de cada BL, el más reciente primero. Devuelve `{ items, page, size, totalItems, totalPages }`; `size` va de 1 a 100. Filtros opcionales y combinables: `status` (del último intento), `source` (`UPLOAD` o `EMAIL`), `blNumber` (contiene, sin distinguir mayúsculas) y `from`/`to` (instantes ISO 8601 sobre la fecha del último intento; `from` inclusivo, `to` exclusivo). Un valor inválido o `from` no anterior a `to` responde 400 |
| `GET /processed-bls/{id}` | Detalle de un BL con todos sus intentos, `source` (`UPLOAD` o `EMAIL`), `receivedFrom` (el remitente, si llegó por correo), `documentAvailable` y `documentRetentionDays` (cuántos días se guarda el PDF) |
| `POST /processed-bls/{id}/reprocess` | Volver a leer y validar el PDF guardado de un BL en `ERROR`; 409 si no está en `ERROR`, si ya se está reprocesando o si el PDF se borró |
| `POST /processed-bls/{id}/approve` | Aprobar manualmente un BL cuyo último intento es `ERROR` por documento ilegible; 409 en otro caso |
| `GET /processed-bls/{id}/document` | El PDF original (`application/pdf`, `inline`, `no-store`); 404 si se borró o es de otra empresa |
| `GET /processed-bls/{id}/sender-notice-preview` | Vista previa del aviso al remitente para el último resultado: `{ kind, recipient, subject, body }`. `kind` es `CORRECTION` (`REJECTED`) o `UNREADABLE` (`ERROR` por documento ilegible o sin número). 409 con el motivo si no corresponde: BL subido a mano, correcto, error técnico, casilla borrada o sin SMTP |
| `POST /processed-bls/{id}/sender-notices` | Pide el aviso: 202 con el aviso `PENDING`. Se envía en segundo plano desde la casilla que recibió el BL, como respuesta al correo original. 409 si ya se pidió para ese resultado (salvo que haya fallado: entonces se vuelve a encolar) |
| `GET /audit-events?page=0&size=50&area=CONFIGURATION` | Solo ADMIN: registro de auditoría de la empresa, del más reciente al más viejo, con `occurredAt`, `area` (`ACCOUNT`, `CONFIGURATION`, `BL`), `action`, `targetType`, `targetId`, `actorEmail` (nulo si lo hizo el sistema) y `summary`. `area` es opcional; `size` va de 1 a 100. Inmutable: la base rechaza modificar o borrar eventos |
| `GET /processed-bls/{id}/sender-notices` | Avisos del BL con `status` (`PENDING`, `SENT`, `FAILED`), `sendAttempts`, `nextAttemptAt` y `lastError`. Si el envío falla, se reintenta a los 1 y 5 minutos; al tercer fallo queda `FAILED` |

## Abrir el backend en IntelliJ IDEA

El proyecto Maven está en `backend/pom.xml`, no en la carpeta raíz. Si abriste la raíz y IntelliJ no reconoce las clases ni muestra las opciones de ejecución, abre `backend/pom.xml` desde el panel Project y selecciona **Add as Maven Project** (o **Load Maven Project**). Espera a que termine la importación. También puedes abrir directamente la carpeta `backend` como proyecto.

En **File → Project Structure → Project**, selecciona un JDK 21. Si no aparece, agrégalo desde su directorio de instalación. Para ejecutar una prueba, abre una clase de `backend/src/test/java` y usa el icono verde junto a la clase o al método. La aplicación se inicia desde `BlValidatorApplication`, pero necesita PostgreSQL, las variables `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` y `GEMINI_API_KEY` en **Environment variables**, y el perfil `dev` en **Active profiles**.

En un mapa de teclas estándar, pulsar **Shift dos veces** abre Search Everywhere; para ejecutar la acción que corresponda al contexto se usa el icono verde o el menú contextual. Los atajos pueden cambiar según el mapa de teclas configurado.

## Lector visual de Gemini

El lector visual usa la [Interactions API](https://ai.google.dev/gemini-api/docs/interactions-overview) de Gemini con el modelo `gemini-3.8-flash` por defecto. La clave se obtiene de `GEMINI_API_KEY` (se crea en Google AI Studio); el modelo puede cambiarse mediante `GEMINI_MODEL`. Las solicitudes se envían con `store: false` para que Google no conserve la interacción. No se necesita configurar la clave para ejecutar las pruebas normales: utilizan respuestas simuladas.

El procesamiento depende solo de la interfaz `BlDocumentReader`; cambiar de proveedor implica escribir otro adaptador (ver `docs/adr/0001-lector-visual-detras-de-interfaz.md`).

**Cuando Gemini falla** (saturado, límite de uso o caído), el sistema se recupera solo:
- **Reintento inmediato:** ante 429 o 5xx, repite la lectura una vez a los 3 s. El log dice qué respondió Gemini (por ejemplo, `Gemini respondió 503`), sin la clave ni el contenido.
- **Reproceso automático:** si igual falla, el BL queda en `ERROR` "Falló el servicio de lectura" y una tarea lo reprocesa sola a los 5, 15 y 60 minutos. El intento queda sin autor y en la auditoría figura como "reprocesado automáticamente".
- **Después de 4 fallas,** queda para **Reprocesar** a mano.

La frecuencia de revisión se configura con `blvalidator.reading.retry-check-interval` (`PT1M` por defecto). Ver `docs/adr/0011-reintentos-ante-fallas-del-servicio-de-lectura.md`.

Para probar la API real con un archivo local, desde `backend` configura las variables y ejecuta la prueba de integración explícitamente:

```bash
read -rsp 'Clave de Gemini: ' GEMINI_API_KEY; printf '\n'; export GEMINI_API_KEY
export BL_TEST_PDF=/ruta/al/documento.pdf
mvn -Dtest=GeminiDocumentReaderLiveIT test
```

Esta prueba **envía el PDF a Gemini dos veces**. En el nivel gratuito no genera cargos, pero tiene límites de uso y **Google puede usar el contenido enviado para mejorar sus productos**: usa solo documentos ficticios o anonimizados. Comprueba la conexión y la estructura de las respuestas. Para comparar opcionalmente los valores leídos con datos que ya conozcas, configura antes `BL_TEST_EXPECTED_NUMBER`, `BL_TEST_EXPECTED_NAME` o `BL_TEST_EXPECTED_DESCRIPTION`; sin esas variables no se verifica la exactitud de los valores. Nunca agregues la clave al código ni al repositorio.
