# ADR 0015: Verificación del alta por correo

**Estado:** aprobado e implementado (2026-12-14). Cambia el registro descrito en el ADR 0002.

## Contexto

`POST /auth/register` recibía nombre de empresa, email y contraseña, creaba la empresa con su ADMIN y devolvía una sesión. Tenía dos problemas conocidos:
- **Nadie verificaba el email:** se podía crear una empresa con un email ajeno.
- **Revelaba qué emails tienen cuenta:** un email repetido respondía 409 "Ya existe una cuenta con ese email". Login y recuperación ya evitaban esa enumeración; el registro era la excepción.

El sistema ya envía correos (ADR 0008), así que la verificación ya era posible.

## Decisión

**Reutilizar el flujo de la invitación** (opción A):

- `POST /auth/register` recibe solo `companyName` y `email`, y responde **siempre 204**.
- **Email nuevo:** crea la empresa y su ADMIN **sin contraseña** y emite un enlace de un solo uso con un propósito nuevo, `REGISTRATION` (24 h; migración V16 amplía el `CHECK` de `password_tokens`). La persona elige su contraseña en la misma pantalla que la invitación y la recuperación (`POST /auth/password-reset`) y después inicia sesión. Usar el enlace demuestra que el email es suyo.
- **Email existente:** no crea nada. Se envía al dueño un aviso "Ya tenés una cuenta", **sin enlace**, que sugiere iniciar sesión o recuperar la contraseña.
- **Las validaciones van antes de mirar si el email existe:** un 400 por nombre inválido solo para emails nuevos también los revelaría.
- **Los dos correos salen después del commit y en otro hilo** (`PasswordLinkSender`, ADR 0008), así la respuesta tarda lo mismo exista o no la cuenta.
- El límite de 5 registros por IP (ADR 0014) se mantiene.

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| B: guardar el registro pendiente en una tabla propia y crear la empresa recién al confirmar | No deja empresas sin activar, pero suma una tabla, un estado y un flujo nuevos. La opción A reutiliza el token, la pantalla y los tests existentes |
| C: crear la cuenta con contraseña y bloquear el login hasta verificar el email | Agrega un estado `verified` a `User` y otro mensaje de error en el login, que de nuevo revelaría qué cuentas existen |
| Mantener el 409 | Simple, pero deja la enumeración de cuentas y no verifica el email |

## Consecuencias

- **El registro ya no revela qué emails existen** y el email del ADMIN queda verificado.
- **Hacen falta dos pasos:** registrarse y abrir el correo. En `dev` y `demo` el enlace aparece en el log.
- **Las empresas abandonadas quedan en la base:** si nadie usa el enlace, la empresa y su ADMIN sin contraseña siguen ahí y **ocupan el email**. Quien vuelve a registrarse recibe el aviso "Ya tenés una cuenta" y puede completar el alta con "Olvidé mi contraseña" (lo cubre un test). Borrar las que no se activen en un plazo quedó pendiente; se resolvió en el addendum.
- **El nombre de la empresa queda fijado** por el primer intento; hoy no se puede cambiar.
- **El frontend no inicia sesión** al registrarse: muestra "Te enviamos un correo…" y vuelve al login.

## Addendum (2026-12-14): borrado de las altas abandonadas

**Decisión (opción A):** una tarea diaria, `AbandonedRegistrationCleanupJob` (3:30), borra las empresas que cumplan las cuatro condiciones:
- tienen usuarios, y ninguno tiene contraseña;
- todos sus usuarios se crearon hace más de `blvalidator.registration.abandoned-after` (7 días);
- no tienen ningún enlace vigente;
- no tienen eventos de auditoría.

Se borran sus enlaces, sus usuarios y la empresa, en una transacción. El email queda libre para registrarse de nuevo.

**Para poder borrarlas, el alta se audita al activarse.** `COMPANY_REGISTERED` se escribe cuando el primer usuario de la empresa elige su contraseña (con el enlace de alta o con la recuperación), no en el registro. `audit_events` es de solo agregado y apunta a la empresa y al usuario (ADR 0010). Si el alta se auditara al registrarse, una empresa abandonada no se podría borrar nunca. No se pierde nada visible: la auditoría solo la ve un ADMIN con sesión, y antes de la activación no hay ninguno.

**Detalles:**
- **Un enlace vigente salva a la empresa:** protege a quien pidió "Olvidé mi contraseña" el último día. Además, como activar una cuenta exige un enlace vigente, nadie puede activar una empresa mientras se borra.
- **"Tiene usuarios" protege a la empresa demo del perfil `dev`,** que no tiene ninguno.
- **Las altas auditadas antes de este cambio no se borran:** el trigger lo impediría.

**Alternativa descartada (B):** no borrar nada, y reenviar el enlace de alta si alguien se registra de nuevo con un email pendiente. Es más simple, pero las empresas vacías se siguen acumulando.

**Con varias instancias,** la tarea correría en cada una. Es inofensivo: el segundo borrado no encuentra nada.
