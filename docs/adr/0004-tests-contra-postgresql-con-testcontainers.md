# ADR 0004: Tests contra PostgreSQL real con Testcontainers

**Estado:** aprobado (2026-12-02).

## Contexto

Los tests del backend corrían contra H2 en memoria en `MODE=PostgreSQL`. H2 imita PostgreSQL, pero no es PostgreSQL: el proyecto ya usa `bytea`, `SELECT ... FOR UPDATE` (en el bloqueo de prefijos y en el candado de reproceso), restricciones CHECK y `TIMESTAMP WITH TIME ZONE`. Por eso el reproceso de BL tuvo que verificarse a mano contra un contenedor temporal. Además no había integración continua.

## Decisión

- **Todos los tests corren contra PostgreSQL 16** con Testcontainers, usando la URL JDBC especial `jdbc:tc:postgresql:16:///blvalidator?TC_DAEMON=true` en `backend/src/test/resources/application.yml`.
  - El driver de Testcontainers levanta el contenedor al abrir la primera conexión.
  - `TC_DAEMON=true` lo mantiene vivo y compartido entre los contextos de Spring durante toda la ejecución.
  - Las clases de test no cambiaron.
- **Se quitó la dependencia de H2.**
- **Testcontainers 1.21.4** en lugar del 1.19.8 que trae Spring Boot 3.3 (propiedad `testcontainers.version`): la versión 1.19 usa la API 1.32 de Docker, que Docker 29 rechaza ("client version 1.32 is too old").
- **CI con GitHub Actions** (`.github/workflows/ci.yml`): un job de backend (`mvn -B test`; el runner `ubuntu-latest` trae Docker) y otro de frontend (`npm ci`, `npm test` y `npm run build`). El workflow tiene permisos de solo lectura y no usa secretos.

## Alternativas consideradas

- **Mantener H2 y sumar tests de integración aparte (`*IT` con failsafe):** `mvn test` seguiría sin necesitar Docker, pero habría dos configuraciones y la mayoría de los tests seguiría probando H2.
- **`@ServiceConnection` con un `PostgreSQLContainer` declarado como bean:** es el enfoque más moderno de Spring Boot, pero obliga a importar una configuración en cada clase de test. Con la URL `jdbc:tc` el cambio es de dos líneas.
- **Una base PostgreSQL fija (la de `compose.yaml`):** los tests ensuciarían datos de desarrollo y dependerían de que esté levantada.

## Consecuencias

- `mvn test` necesita Docker en ejecución; sin Docker, los tests fallan al arrancar con "Could not find a valid Docker environment".
- La suite pasó de unos 17 s a unos 19 s en local, incluido el arranque del contenedor.
- Los tests prueban el mismo motor que producción: un error de tipos o de SQL específico de PostgreSQL aparece en los tests y no recién al desplegar.
- Ryuk (un contenedor auxiliar de Testcontainers) borra el contenedor de PostgreSQL al terminar la JVM, incluso si los tests se interrumpen.
