# ADR 0008: Correo saliente del sistema, enviado después del commit

**Estado:** aprobado e implementado (2026-12-04).

## Contexto

Las invitaciones y la recuperación de contraseña generan un enlace de un solo uso. Hasta ahora solo se escribía en el log (perfiles `dev` y `demo`), y fuera de esos perfiles la aplicación no arrancaba. Para usar el sistema con personas reales hay que enviar esos enlaces por correo.

Hay dos detalles que importan. `PasswordTokenService.issueAndSend` corre dentro de una transacción. Y la recuperación responde 204 exista o no la cuenta, para no revelar qué emails están registrados.

## Decisión

**SMTP del sistema.** Se configura con variables de entorno (`SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `MAIL_FROM`) y se usa para invitaciones y recuperación. La persona que recupera su contraseña no puede depender de que el ADMIN de su empresa haya configurado algo. El SMTP por empresa para los avisos al remitente se decide en el [ADR 0009](0009-avisos-al-remitente-con-outbox.md).

**Envío después del commit y en otro hilo:**
- `PasswordTokenService` publica el evento `PasswordLinkIssued` en lugar de llamar al notificador.
- `PasswordLinkSender` lo recibe con `@TransactionalEventListener` (fase `AFTER_COMMIT` por defecto) y `@Async` (`@EnableAsync`), y llama a `PasswordResetNotifier`.
- En producción, `SmtpPasswordResetNotifier` (`@Profile("!dev & !demo")`) envía un correo de texto plano con el enlace y su vencimiento. Si falta `SMTP_HOST` o `MAIL_FROM` no es una dirección válida, la aplicación no arranca.
- Si el envío falla, se registra un aviso con el tipo de enlace, el email y la clase de la excepción, **nunca el enlace**. No se reintenta: la persona puede pedir otro enlace, y cada pedido invalida los anteriores.

**TLS.** Solo se acepta STARTTLS obligatorio (`mail.smtp.starttls.required=true`, puerto 587 por defecto) con verificación del nombre del servidor y timeouts de 10 s. Un servidor que no ofrece STARTTLS se rechaza, en lugar de enviar en claro. SMTPS (puerto 465) queda fuera por ahora.

**Healthcheck.** Se desactiva el indicador de salud del correo (`management.health.mail.enabled=false`). Si el SMTP se cae, el backend no debe figurar como no saludable, porque Caddy dejaría de enviarle tráfico y se caería toda la aplicación por un servicio secundario.

**Duración de los enlaces.** Pasa a `PasswordTokenPurpose.validity()`, para que el servicio y el texto del correo usen la misma regla.

## Alternativas consideradas

- **Envío sincrónico dentro de la transacción:** es lo más simple, pero la recuperación tardaría lo que tarde el SMTP solo cuando la cuenta existe. Midiendo el tiempo de respuesta se podría saber qué emails están registrados. Además, la conexión a la base quedaría tomada mientras se espera a un servidor externo.
- **Tabla *outbox* con reintentos:** garantiza la entrega, pero un enlace perdido se resuelve pidiendo otro. Se reserva para los avisos al remitente (ADR 0009), donde el fallo tiene que quedar visible y no se dupliquen avisos.
- **Un SMTP por empresa también para los enlaces:** quien no puede entrar no debería depender de la configuración de su empresa.

## Consecuencias

- **Un correo perdido no se reintenta.** Queda en el log y la persona debe pedir otro enlace. Una invitación perdida no se puede reenviar todavía (hoy invitar de nuevo el mismo email da 409).
- **Queda una diferencia de tiempo pequeña.** Medido localmente: unos 5 ms sin cuenta y 13 ms con cuenta, por la escritura del token. Antes la diferencia habría sido de segundos. Eliminarla del todo exigiría hacer el mismo trabajo en la base para cuentas inexistentes.
- **Los tests de API de `auth` ya no son `@Transactional`:** el correo sale después del commit y un test que se revierte nunca lo dispararía. Usan empresas y emails aleatorios, así que los datos que quedan no interfieren. En los tests, `@Async` corre en el mismo hilo (`SynchronousAsyncConfiguration`).
- **`compose.prod.yaml` toma el perfil de `SPRING_PROFILES_ACTIVE`:** `demo` por defecto, `prod` para enviar correos.
