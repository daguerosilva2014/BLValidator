# ADR 0010: Auditoría con eventos en la misma transacción

**Estado:** aprobado e implementado (2026-12-04).

## Contexto

Hay que registrar las acciones administrativas y las que afectan el procesamiento o la resolución de un BL, con empresa, actor, momento y acción, sin secretos, y sin que una empresa vea los eventos de otra. El catálogo, la retención y quién consulta estaban sin decidir.

Hay una restricción de diseño: `auth` tiene que registrar eventos (alta de empresa, invitaciones, contraseñas) y la consulta de la auditoría necesita `CurrentUser`, que está en `auth`. Si `auth` llamara a `audit` y `audit` usara `auth`, se formaría un ciclo, y ArchUnit lo rechaza.

## Decisión

**Mecanismo.** Cada servicio llama a `AuditTrail` (en `common`), que publica un `AuditableAction`. `AuditRecorder` (en `audit`) lo escucha con un `@EventListener` **sincrónico** y lo guarda en **la misma transacción**, con `Propagation.MANDATORY`:
- Si la acción se revierte, el registro también.
- Si el registro falla, la acción falla: no puede quedar un cambio sin auditar.
- Publicar fuera de una transacción lanza una excepción, en vez de guardar el registro por separado.
- `audit` depende de `auth` y `common`, y nadie depende de `audit`: no hay ciclos.

**Actor.**
- Por defecto, el usuario de la sesión (`CurrentUser.find()`), como `AuditorAware` en Spring Data.
- Sin sesión pero con una persona identificada (alta de la empresa, elegir contraseña con un enlace): `recordAs` con el actor explícito.
- Sin sesión ni persona (ingesta, envío de avisos): el sistema (`actor_user_id` nulo).
- Se guarda el id y una copia del email en ese momento.

**Catálogo** (`common/AuditAction`):

| Área | Acciones |
|---|---|
| Cuentas | Alta de empresa, invitación, habilitar o deshabilitar, contraseña elegida, sesiones cerradas |
| Configuración | Plantilla creada; campo agregado, editado o borrado; naviera creada o editada; casilla creada, editada o borrada |
| BL | Subido, recibido por correo, reprocesado, aprobado manualmente, aviso pedido, aviso fallido definitivamente |

No se registran lecturas, vistas previas, pruebas de conexión, inicios de sesión ni ciclos de sondeo.

**Contenido.** Área, acción, tipo e id del objeto, actor y un resumen en texto con el antes y el después (`AuditTrail.change`). De una casilla se registra "se cambió la contraseña", nunca su valor.

**Inmutable.** La entidad no tiene setters, el repositorio no tiene métodos para modificar ni borrar, y un trigger de PostgreSQL rechaza `UPDATE`, `DELETE` y `TRUNCATE` sobre `audit_events`.

**Consulta.** `GET /api/v1/audit-events` (solo ADMIN, solo su empresa), paginada (hasta 100), del más reciente al más viejo y con filtro opcional por área. Pantalla en Administración → Auditoría.

**Retención:** indefinida por ahora.

## Alternativas consideradas

- **Llamada directa a `AuditLog` desde cada servicio:** es más directa, pero crea el ciclo `auth` ↔ `audit`; para evitarlo habría que mover `CurrentUser` a otro paquete.
- **`@TransactionalEventListener(AFTER_COMMIT)`:** sirve para efectos externos (ADR 0008), pero acá permitiría una acción confirmada sin su registro si el guardado fallara.
- **Anotación `@Audited` con AOP sobre los controllers:** registra la llamada HTTP y no el hecho de negocio, no conoce el valor anterior y es difícil de seguir.
- **Hibernate Envers o triggers de historial por tabla:** guardan cambios de filas, no acciones con significado, y no saben quién las hizo.
- **El actor como parámetro explícito en cada servicio:** es más explícito, pero cambia unas diez firmas que hoy solo reciben la empresa.
- **Resumen en JSON (`jsonb`):** permitiría filtrar por campos, pero hoy solo se muestra, y el texto es más simple.

## Consecuencias

- **Un error al auditar hace fallar la operación del usuario.** Es intencional.
- **El registro duplica en parte datos del historial de BL** (quién subió o aprobó cada intento). Son vistas distintas: el historial es del BL; la auditoría, de la empresa.
- **Un evento con un formato viejo no se puede corregir:** es el precio de la inmutabilidad (ocurrió durante la verificación, con el resumen de una casilla).
- **La retención indefinida crece con el uso.** Un plazo se puede agregar con una tarea diaria, pero entonces el trigger tendría que permitir el `DELETE` de esa tarea.
- **Se agregan unas pocas escrituras por acción, en la misma transacción.**

**Nota (2026-12-14):** desde el addendum del ADR 0015, `COMPANY_REGISTERED` se registra cuando se activa la empresa (el primer usuario elige su contraseña), no en el registro. Así, una alta abandonada no deja filas de solo agregado y se puede borrar.
