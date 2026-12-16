# ADR 0009: Avisos al remitente desde la casilla, con outbox

**Estado:** aprobado e implementado (2026-12-04).

## Contexto

Un BL que llega por correo puede tener errores (`REJECTED`) o ser ilegible. Hace falta avisarle al remitente para que lo corrija, que el SMTP sea el de la empresa, que un fallo de envío quede visible y que no se dupliquen avisos. La lectura con IA todavía no se verificó con BL reales: un falso `REJECTED` le pediría una corrección equivocada a un tercero, y un correo enviado no se puede deshacer.

## Decisión

**Desde dónde.** El aviso sale **desde la misma casilla que recibió el BL**. A cada casilla se le agrega un SMTP opcional (`smtp_host` y `smtp_port`) que usa las mismas credenciales cifradas que IMAP, y el aviso va **como respuesta al correo original** (`In-Reply-To` y `References` con su Message-ID), en el mismo hilo. El remitente es el usuario de la casilla.

**Solo SMTPS (TLS implícito, puerto 465 por defecto)**, con verificación del nombre del servidor, timeouts de 10 s y la misma protección contra SSRF que IMAP. Es el mismo criterio que con IMAPS (ADR 0007). STARTTLS (587) queda fuera por ahora; GreenMail tampoco lo soporta en SMTP, así que no se podría probar.

**Cuándo.** Siempre lo pide una persona, después de ver una vista previa:

| Último resultado | Aviso |
|---|---|
| `REJECTED` | `CORRECTION`: lista los campos que no coinciden o faltan, con el valor esperado y el encontrado |
| `ERROR` por `DOCUMENT_UNREADABLE` o `BL_NUMBER_NOT_FOUND` | `UNREADABLE`: pide reenviarlo en mejor calidad |
| `ERROR` técnico (naviera, plantilla, IA) o `VALIDATED` | No corresponde (409 con el motivo) |
| BL subido a mano | No hay remitente (409) |

**Outbox.** El pedido se guarda en `sender_notices` con el asunto y el texto exactos (la vista previa es lo que se envía) y estado `PENDING`. La clave única por intento de validación (`attempt_id`) evita dos avisos del mismo resultado, aunque haya un doble clic o dos personas a la vez. `SenderNoticeJob` (`@Scheduled`, cada minuto) toma los vencidos y los envía **fuera de transacción**, y guarda el resultado en otra transacción corta:
- **Éxito:** `SENT`.
- **Fallo:** se reintenta a 1 y 5 minutos; al tercer fallo, `FAILED` con el motivo, que se muestra en la API.
- **Casilla borrada:** `FAILED` sin reintentos.
- **Un aviso `FAILED`** se puede volver a pedir (por ejemplo, después de corregir la contraseña).

**Entrega "al menos una vez".** Si el proceso se corta después de que el SMTP aceptó el correo y antes de guardar `SENT`, el aviso se reenvía. Cada aviso lleva un Message-ID fijo (`<notice-{id}@blvalidator>`) para que se pueda reconocer el duplicado.

**Dependencias.** Paquete nuevo `notice`, que depende de `history`, `ingestion`, `mailbox` y `client`. Nadie depende de él, así que no hay ciclos (lo verifica ArchUnit). La contraseña descifrada no sale del paquete `mailbox`: `notice` llama a `MailboxService.send`.

## Alternativas consideradas

- **Configuración SMTP aparte por empresa:** cumple el requisito, pero obliga a repetir el CRUD, el cifrado, la prueba y la pantalla de casillas para guardar credenciales que ya existen en la casilla.
- **SMTP del sistema con `Reply-To`:** reutiliza el correo del ADR 0008, pero el remitente recibe un correo de un dominio ajeno, que puede confundirlo o caer en spam, y contradice el requisito de usar el SMTP de la empresa.
- **Enviar los `REJECTED` automáticamente:** ahorra un paso, pero hasta verificar la lectura con BL reales el riesgo de un aviso equivocado es alto. Puede ser una opción por empresa más adelante.
- **Enviar dentro del request:** el usuario esperaría al SMTP, un fallo no tendría reintento y no quedaría registro del intento.
- **`SELECT … FOR UPDATE SKIP LOCKED` para tomar pendientes:** solo hace falta con varias instancias del backend, y hoy hay una (igual que en el ADR 0007).

## Consecuencias

- **Casillas existentes:** quedan sin SMTP hasta que un ADMIN lo configure.
- **Editar una casilla reemplaza todos sus datos:** si la petición no trae `smtpHost`, la casilla queda sin SMTP. La pantalla siempre envía los campos SMTP, así que solo un cliente que no los conozca podría borrarlos.
- **Precisión de tiempos:** PostgreSQL redondea a microsegundos. La entidad trunca sus fechas para que "¿ya venció?" dé lo mismo en memoria y en la base; un test lo detectó de forma intermitente.
- **Un solo hilo de tareas programadas:** el sondeo de casillas (que puede tardar por la IA), el borrado de PDF y el envío de avisos comparten el planificador de Spring, así que un sondeo lento demora los avisos. Es aceptable con esta carga; si no, se agranda `spring.task.scheduling.pool.size`.
- **Proveedores:** hace falta que el servidor ofrezca SMTPS. Gmail lo ofrece (smtp.gmail.com:465 con contraseña de aplicación).
