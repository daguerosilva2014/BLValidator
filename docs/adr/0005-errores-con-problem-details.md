# ADR 0005: Errores de la API con RFC 9457 (Problem Details)

**Estado:** aprobado (2026-12-02).

## Contexto

La API devolvía los errores con un formato propio, `{ "message": "..." }`, armado con el record `ApiError`. Funcionaba, pero tenía dos problemas:
- no era un estándar, así que cualquier cliente nuevo tenía que aprender ese formato;
- `ApiError` vivía en el paquete `api` y lo usaba `SecurityConfig` (paquete `auth`) para el 401, mientras que `ApiExceptionHandler` (paquete `api`) conocía las excepciones de `auth`. Eso formaba un ciclo entre paquetes.

## Decisión

- **Todos los errores siguen RFC 9457:** `Content-Type: application/problem+json` y el cuerpo `{ "type", "title", "status", "detail", "instance" }`.
  - `detail` lleva el mismo mensaje en español que antes llevaba `message`.
  - `title` es la frase estándar del código HTTP.
  - `instance` es la ruta de la solicitud.
  - `type` queda en `about:blank`: todavía no hay páginas que documenten cada tipo de error.
- **`ApiExceptionHandler`** devuelve el `ProblemDetail` de Spring Framework 6, y Spring toma el código HTTP del propio objeto.
- **El 401 de `SecurityConfig`** también escribe un `ProblemDetail`. Ocurre en el filtro de seguridad, antes de llegar a un controller, por eso no pasa por el handler.
- **Se borró `ApiError`**, y con eso `auth` deja de depender de `api`. Junto con el traslado de `DocumentSection` a `template`, el proyecto queda sin ciclos entre paquetes. El test `ArchitectureTest` (ArchUnit) lo verifica en cada build.
- **El frontend** lee `detail` en `api.ts`.

## Alternativas consideradas

- **Mantener `{ message }` y mover `ApiError` a `common`:** rompe el ciclo con menos cambios, pero conserva un formato propio.
- **Activar `spring.mvc.problemdetails.enabled`:** solo cubre las excepciones propias de Spring MVC, no las del dominio. Hacía falta el handler igual.
- **Definir URIs de `type` por cada error** (por ejemplo, `/problems/bl-not-in-error`): es útil cuando un cliente distingue errores por tipo. Hoy el frontend solo muestra `detail`; se puede agregar sin romper el contrato.

## Consecuencias

- **Cambio de contrato:** un cliente que leía `message` deja de funcionar. Hoy el único cliente es el frontend del proyecto, que se actualizó en el mismo cambio.
- Los errores se pueden reconocer por su `Content-Type`, y las herramientas que entienden RFC 9457 los muestran bien.
