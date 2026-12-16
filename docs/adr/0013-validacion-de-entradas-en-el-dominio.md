# ADR 0013: Validación de entradas en el dominio, sin Bean Validation

**Estado:** aprobado (2026-12-14). No requiere código nuevo.

## Contexto

Los DTOs no usan Bean Validation: ningún `record` de entrada (`CarrierRequest`, `FieldRequest`, `MailboxRequest`, `RegisterRequest` y los demás) tiene `@NotBlank`, `@Size` ni `@Valid`.

Al revisarlo, las entradas **ya se validan**, en otra capa:
- Los constructores y métodos de `Carrier`, `Template`, `TemplateField`, `Mailbox` y `User` rechazan nulos, textos vacíos, largos, puertos, emails y hosts inválidos. `PasswordPolicy` valida las contraseñas.
- Lo que solo se sabe consultando la base (prefijos superpuestos, email repetido, recursos de otra empresa) lo validan los servicios.
- Todo se traduce en `IllegalArgumentException` → 400 con Problem Details (ADR 0005), con el motivo en `detail`.

El enfoque se llama **modelo siempre válido**: una entidad no puede existir en un estado inválido, venga de la API, de la ingesta por correo o de un test.

## Decisión

**No se agrega Bean Validation. Las reglas de entrada viven en el dominio**, que es su única fuente de verdad. Los DTOs solo transportan datos y el controlador traduce el formato HTTP.

Motivos:
- **Sin duplicar reglas:** `@Size(max = 255)` en el DTO repetiría el límite de la entidad, y el día que cambie habría que acordarse de cambiarlo dos veces.
- **Las reglas valen para todas las entradas:** la ingesta por correo crea BL sin pasar por ningún controlador; si la validación estuviera solo en los DTOs, esa vía quedaría sin validar.
- **Lo que se gana hoy no se usa:** los formularios muestran un solo mensaje de error, no un error por campo.

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| Bean Validation en los DTOs, además del dominio | Duplica cada regla en dos lugares que pueden desincronizarse |
| Bean Validation solo para la forma (obligatorios y formato de email) con errores por campo en la respuesta | Útil si los formularios marcaran cada campo; hoy no lo hacen. Suma una dependencia (`spring-boot-starter-validation`) |
| Bean Validation en las entidades (`@NotBlank` en los atributos JPA) | Valida al persistir, no al construir: una entidad inválida podría existir en memoria y usarse antes de guardarse |

## Consecuencias

- **Un error por vez:** si una solicitud tiene dos campos inválidos, la respuesta informa el primero que encuentra la entidad.
- **Sin errores por campo:** el 400 no dice qué campo falló de forma estructurada, solo en el texto de `detail`.
- **La documentación OpenAPI**, si se genera en el futuro, no va a mostrar las restricciones de cada campo.
- Si los formularios necesitaran marcar cada campo con su error, se reconsidera la segunda alternativa.
