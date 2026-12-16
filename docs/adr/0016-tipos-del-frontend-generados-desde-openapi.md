# ADR 0016: Tipos del frontend generados desde OpenAPI

**Estado:** aprobado e implementado (2026-12-14).

## Contexto

`frontend/src/types.ts` repetía a mano cada DTO del backend. Si el backend renombraba un campo o lo volvía opcional, el frontend seguía compilando y fallaba recién en ejecución. Pasó con `documentRetentionDays`: hubo que acordarse de agregarlo en los dos lados.

## Decisión

1. **El backend genera la especificación con springdoc** (`springdoc-openapi-starter-webmvc-api` 2.6.0, sin Swagger UI). Solo está habilitada en los tests (`springdoc.api-docs.enabled`). En producción `/v3/api-docs` no existe.
2. **El contrato se versiona como archivo:** `frontend/openapi.json`. `OpenApiContractTest` lo compara con la especificación real y falla si no coinciden. Se regenera con `mvn test -Dtest=OpenApiContractTest -Dopenapi.update=true`.
3. **El frontend genera sus tipos con `openapi-typescript`** (dependencia de desarrollo): `npm run generate:api` escribe `src/api-schema.ts`. `types.ts` pasa a ser una lista de alias con los nombres de siempre, así el resto del código no cambió.
4. **La CI verifica los dos eslabones:** el test del backend controla que `openapi.json` coincida con la API, y el job del frontend controla que `api-schema.ts` coincida con `openapi.json`.
5. **Los campos obligatorios se marcan con un ajuste global (opción A).** springdoc considera opcional todo campo de un record, y con eso TypeScript trataría cada campo como `T | undefined`. `OpenApiConfig` marca todas las propiedades como obligatorias, y como `nullable` solo las que llevan `@Nullable` (de Spring).

## Alternativas consideradas

- **`@Schema(requiredMode = REQUIRED)` en cada campo (opción B):** es más explícito, pero son decenas de anotaciones repetidas. Con la opción A, las anotaciones quedan solo donde aportan información: en los campos que pueden ser null.
- **Generar en el build con el plugin de Maven de springdoc:** levanta la aplicación entera durante el build y necesita una base. El test ya tiene ese entorno (Testcontainers).
- **Generar también el cliente HTTP (`openapi-fetch` u `orval`):** suma otra dependencia y reescribe `api.ts`. Con los tipos alcanza para detectar desincronizaciones.
- **Publicar `/v3/api-docs` en producción:** no lo usa nadie y le muestra a un atacante el mapa completo de la API.

## Consecuencias

- **Un cambio en un DTO tiene tres pasos:** cambiar el record, regenerar `openapi.json` con el test y correr `npm run generate:api`. Si se olvida alguno, la CI falla.
- **Un campo que puede ser null tiene que llevar `@Nullable`.** Si falta, el contrato dice que nunca es null y TypeScript no obliga a contemplarlo. Es la regla que hay que revisar en cada DTO nuevo.
- **Los esquemas de las solicitudes también quedan con todo obligatorio.** Un campo opcional de una solicitud, como la contraseña al editar una casilla, figura como "obligatorio y nullable": Jackson acepta igual que falte. Los tipos de las solicitudes de `api.ts` siguen escritos a mano.
- **`openapi-typescript` 7.13 declara `typescript ^5` y el proyecto usa TypeScript 6.** Un `overrides` en `package.json` le hace usar la versión del proyecto. Se verificó que genera los tipos correctamente. Al actualizarlo hay que revisar si ya no hace falta.
- **Los enums no tienen un esquema propio:** llegan como uniones dentro de cada DTO, y `types.ts` los toma de ahí (`BlSummary['status']`).
