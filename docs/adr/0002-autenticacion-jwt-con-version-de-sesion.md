# ADR 0002: Autenticación con JWT stateless y versión de sesión

**Estado:** aprobado (2026-12-01).

## Contexto

Hasta ahora todas las solicitudes usaban una empresa demo fija (`CurrentClient`). El sistema necesita registro de empresa con su primer ADMIN, login, roles `ADMIN`/`USER`, aislamiento por empresa, JWT con versión de sesión para invalidar tokens, recuperación de contraseña con token de un solo uso y límites de intentos.

## Decisión

- **Validación del JWT con el resource server de Spring** (`spring-boot-starter-oauth2-resource-server`): Spring verifica firma HS256 (clave `JWT_SECRET`, mínimo 32 bytes) y expiración (8 h). Un `Converter` propio (`SessionVersionJwtConverter`) consulta la base en cada solicitud y rechaza el token si el usuario está deshabilitado o si el claim `ver` no coincide con `session_version`.
- **El token solo lleva `sub` (usuario) y `ver`.** Empresa y rol se leen de la base en cada solicitud, así una baja o un cambio se aplican sin esperar al vencimiento. Costo: una consulta por solicitud.
- **`CurrentUser`** es el único punto que obtiene empresa y usuario del `SecurityContext`; reemplazó a `CurrentClient` sin tocar los servicios.
- **Roles con `@PreAuthorize`:** navieras (alta/edición) y usuarios solo `ADMIN`.
- **Email único global** y normalizado en minúsculas; el login pide solo email y contraseña.
- **Contraseñas con BCrypt** (8 a 72 bytes). El login compara contra un hash ficticio si el email no existe, para no revelar cuentas por tiempo de respuesta, y responde el mismo mensaje en todos los fallos.
- **Enlaces de un solo uso** (`password_tokens`): 32 bytes aleatorios, solo se guarda su SHA-256. Recuperación 30 min, invitación 72 h. El mismo flujo sirve para recuperar contraseña y para que un usuario invitado elija la suya (el ADMIN nunca la conoce). Cambiar la contraseña incrementa la versión de sesión.
- **Entrega de enlaces por la interfaz `PasswordResetNotifier`.** Solo existe `LoggingPasswordResetNotifier` (perfil `dev`); fuera de `dev` la aplicación no arranca hasta que exista otra implementación (resuelto con SMTP en el [ADR 0008](0008-correo-saliente-despues-del-commit.md)).
- **Límite de intentos en memoria** (`AttemptLimiter`; reemplazado por Bucket4j en PostgreSQL, ADR 0014): login 5 fallos/15 min por email+IP, registro 5/h por IP, recuperación 3/15 min por email+IP → 429.
- **Frontend:** token en `sessionStorage`, enviado en `Authorization: Bearer`. Sin cookies, por eso CSRF está deshabilitado.
- **Paquete único `auth`** para usuarios, tokens y seguridad: separar `user` y `auth` creaba una dependencia circular.

## Alternativas consideradas

- **jjwt con filtro propio:** más visible, pero más código de seguridad escrito a mano.
- **Cookie `httpOnly`:** protege el token de un XSS, pero exige SameSite y protección CSRF; se descartó por complejidad en esta etapa.
- **Bucket4j:** más robusto, pero agrega una dependencia y sigue en memoria sin Redis.

## Consecuencias

- Un XSS podría leer el token de `sessionStorage`; se mitiga con vigencia corta y la invalidación por versión.
- El límite de intentos se reinicia al reiniciar el backend y no se comparte entre instancias (resuelto en el ADR 0014).
- El registro devolvía 409 si el email ya tenía cuenta y no verificaba el email (resuelto en el ADR 0015).
- Los datos creados con la empresa demo quedaron sin usuarios que puedan verlos.
