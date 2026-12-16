# ADR 0007: Casillas IMAP e ingesta de correos

**Estado:** aprobado e implementado (2026-12-03).

## Contexto

Hoy un BL solo entra si alguien sube el PDF a mano. El producto promete leer los adjuntos que llegan por correo a las casillas de cada empresa. Para eso hay que guardar credenciales de terceros, conectarse a servidores elegidos por el cliente y procesar cada adjunto una sola vez, aunque el sistema se caiga a mitad de camino.

## Decisión

**Entregas.** El trabajo se divide en tres partes (casillas, ingesta y frontend), para que cada diff se pueda revisar.

**Casillas:**
- **Datos:** tabla `mailboxes`, solo para ADMIN (`/api/v1/mailboxes`), aislada por empresa. Guarda `connected_at` (fecha de alta), que la ingesta usa para ignorar correos anteriores.
- **Solo IMAPS (TLS implícito, puerto 993 por defecto),** con `checkserveridentity=true`. Sin TLS, la contraseña viajaría en claro. STARTTLS queda fuera por ahora.
- **Cifrado de la contraseña con `Encryptors.delux` de Spring Security:** AES-256-GCM, clave derivada con PBKDF2 de `MAILBOX_ENCRYPTION_PASSWORD` y `MAILBOX_ENCRYPTION_SALT`, IV aleatorio en cada cifrado y detección de alteraciones. Si la configuración es débil, la aplicación no arranca. La contraseña nunca se devuelve, ni siquiera cifrada, y nunca se registra en logs.
- **Unicidad:** índice único (empresa, `lower(host)`, `lower(username)`, carpeta). El servicio hace flush para que la violación se traduzca a 409 dentro del request y no al hacer commit.
- **Prueba de conexión:** `POST /{id}/connection-test` responde siempre 200 con `{ success, message }` y mensajes genéricos. Tiene timeouts de 10 s y se ejecuta sin transacción, para no retener una conexión a la base.
- **Protección contra SSRF:** se rechazan hosts que resuelven a direcciones loopback, privadas, link-local, multicast o IPv6 ULA, salvo con `blvalidator.mailbox.allow-private-hosts=true` (solo en tests).

**Ingesta:**
- **Sondeo:** `MailboxPollingJob`, con `@Scheduled(fixedDelay)` cada 2 minutos y sin ciclos superpuestos. Se puede apagar con `blvalidator.mailbox.polling-enabled=false`.
- **Selección:** correos `UNSEEN` con `INTERNALDATE >= connected_at` (truncado a segundos), los más viejos primero, hasta 20 por casilla y por ciclo. Cada PDF adjunto (`application/pdf` o `.pdf`) es un BL independiente. Los de más de 20 MB se saltean.
- **Lectura sin efectos secundarios:** `mail.imaps.peek=true`, para que descargar un adjunto no marque el correo como leído.
- **Idempotencia:** por cada PDF, en este orden:
  1. si el SHA-256 ya figura en `ingested_attachments` para esa casilla y ese Message-ID (o `uid:<uidvalidity>:<uid>` si no hay Message-ID), se saltea sin llamar a la IA;
  2. se evalúa con IA fuera de transacción;
  3. **una sola transacción** guarda el BL, el PDF, el intento y la fila de `ingested_attachments`;
  4. si todos los PDF del correo quedaron registrados, se marca `\Seen`.
  
  Esto ajusta la idea inicial de "registrar antes de procesar": registrar por separado podía dejar un adjunto marcado sin su BL si el proceso se cortaba en el medio.
- **Errores:** la falla de una casilla queda en `mailboxes.last_error` (con mensajes genéricos) y no frena a las demás. Si la IA falla, el BL queda en `ERROR` (`READING_SERVICE_FAILED`), el correo se marca leído y el BL se puede reprocesar.
- **Trazabilidad:** `ingested_attachments` guarda el remitente, el asunto y el nombre del archivo; se usan para avisar al remitente ([ADR 0009](0009-avisos-al-remitente-con-outbox.md)). Si se borra la casilla, `mailbox_id` pasa a nulo y el registro se conserva.

**Interfaz y origen del BL:**
- La pantalla Configuración → Casillas es solo para ADMIN.
- El origen del BL se guarda en `processed_bls`: `source` (`UPLOAD` o `EMAIL`) y `received_from`. Así `history` no depende de `ingestion` y no se forma un ciclo.
- El remitente queda duplicado en `ingested_attachments`. Se aceptó porque es un dato inmutable del BL.
- Se descartaron leer `ingested_attachments` desde `history` con SQL nativo (acoplamiento oculto que ArchUnit no ve) y un puerto `BlOriginLookup` (abstracción y consulta extra para un dato fijo).

## Alternativas consideradas

- **AES-GCM escrito a mano con JCA:** más control y más didáctico, pero se eligió reutilizar una implementación revisada que ya viene con Spring Security.
- **pgcrypto:** la clave viajaría en cada consulta SQL y podría quedar en los logs de la base.
- **IMAP IDLE:** avisos al instante, pero exige una conexión y un hilo por casilla, reconexiones y keep-alive, para una latencia que en este dominio no importa.
- **Solo el flag `\Seen` para deduplicar:** si el proceso se corta entre procesar y marcar, o si alguien marca el correo como no leído, el BL se procesa dos veces.
- **Interfaz (puerto) para el conector IMAP:** hoy hay una sola implementación y se prueba con GreenMail. No hace falta la abstracción.

## Consecuencias

- **Dos secretos nuevos que hay que guardar fuera del servidor.** Perderlos o cambiarlos deja ilegibles las contraseñas guardadas, que hay que volver a cargar. La rotación de claves está pendiente.
- **Proveedores:** Gmail y Outlook requieren contraseñas de aplicación; OAuth2 queda fuera de alcance.
- **DNS rebinding:** el control de SSRF resuelve DNS al validar, y un DNS malicioso podría devolver otra IP al conectar. Es aceptable a esta escala.
- **Tests:** usan GreenMail (IMAPS en memoria), sin depender de casillas reales en la CI.
- **Una sola instancia del backend:** con varias, la clave única evita BL duplicados, pero cada instancia pagaría la lectura con IA. Coordinar instancias (por ejemplo, con ShedLock) queda fuera de alcance.
- **Correos leídos por personas:** un correo que alguien lee antes que el sistema no se procesa; conviene una casilla o carpeta dedicada.
