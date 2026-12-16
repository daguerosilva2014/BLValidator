# Decisiones de arquitectura

Cada ADR (*Architecture Decision Record*) explica una decisión: el contexto, lo que se eligió, las alternativas descartadas y las consecuencias. Todos están aprobados. Describen lo que se sabía en su fecha; cuando una decisión posterior cambia una anterior, el texto lo indica.

| ADR | Decisión | Fecha |
|---|---|---|
| [0001](0001-lector-visual-detras-de-interfaz.md) | Lector visual de Gemini detrás de una interfaz | 2026-12-01 |
| [0002](0002-autenticacion-jwt-con-version-de-sesion.md) | Autenticación con JWT stateless y versión de sesión | 2026-12-01 |
| [0003](0003-pdf-en-postgresql-y-candado-de-reproceso.md) | PDF en PostgreSQL y candado de reproceso | 2026-12-02 |
| [0004](0004-tests-contra-postgresql-con-testcontainers.md) | Tests contra PostgreSQL real con Testcontainers | 2026-12-02 |
| [0005](0005-errores-con-problem-details.md) | Errores de la API con RFC 9457 (Problem Details) | 2026-12-02 |
| [0006](0006-despliegue-con-docker-compose-y-caddy.md) | Despliegue con Docker Compose y Caddy | 2026-12-02 |
| [0007](0007-casillas-imap-e-ingesta.md) | Casillas IMAP e ingesta de correos | 2026-12-03 |
| [0008](0008-correo-saliente-despues-del-commit.md) | Correo saliente del sistema, enviado después del commit | 2026-12-04 |
| [0009](0009-avisos-al-remitente-con-outbox.md) | Avisos al remitente desde la casilla, con outbox | 2026-12-04 |
| [0010](0010-auditoria-con-eventos-en-la-misma-transaccion.md) | Auditoría con eventos en la misma transacción | 2026-12-04 |
| [0011](0011-reintentos-ante-fallas-del-servicio-de-lectura.md) | Reintentos ante fallas del servicio de lectura | 2026-12-11 |
| [0012](0012-conservacion-del-historial-de-resultados.md) | Conservación del historial de resultados | 2026-12-14 |
| [0013](0013-validacion-de-entradas-en-el-dominio.md) | Validación de entradas en el dominio, sin Bean Validation | 2026-12-14 |
| [0014](0014-limite-de-intentos-con-bucket4j-en-postgresql.md) | Límite de intentos con Bucket4j en PostgreSQL | 2026-12-14 |
| [0015](0015-verificacion-del-alta-por-correo.md) | Verificación del alta por correo | 2026-12-14 |
| [0016](0016-tipos-del-frontend-generados-desde-openapi.md) | Tipos del frontend generados desde OpenAPI | 2026-12-14 |
