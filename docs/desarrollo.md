# Guía de desarrollo

## Requisitos

- Java 21 y Maven
- Docker
- Node.js 26 (la versión está en `frontend/.nvmrc`; el mínimo es 22.12)

## Levantar el entorno

### 1. Variables

Creá un archivo `.env` en la raíz. Git lo ignora.

```bash
DB_USERNAME=blvalidator
DB_PASSWORD=una-clave-local
DB_PORT=5432
DB_URL=jdbc:postgresql://localhost:5432/blvalidator
JWT_SECRET=                     # openssl rand -base64 48
MAILBOX_ENCRYPTION_PASSWORD=    # openssl rand -base64 48
MAILBOX_ENCRYPTION_SALT=        # openssl rand -hex 16
FRONTEND_URL=http://localhost:5173
GEMINI_API_KEY=                 # opcional
```

Si el puerto 5432 está ocupado, cambialo en `DB_PORT` y en `DB_URL`.

### 2. Base de datos y backend

```bash
set -a; source .env; set +a
docker compose up -d
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

Flyway aplica las migraciones al arrancar. Con el perfil `dev`, los enlaces de alta, invitación y recuperación se escriben en el log en lugar de enviarse por correo.

### 3. Frontend

```bash
cd frontend
npm ci
npm run dev
```

Vite reenvía `/api` al backend en `localhost:8080`, así que no hace falta configurar CORS.

## Recorrido de prueba

1. Elegí **Crear una empresa** y abrí el enlace que aparece en el log del backend.
2. Creá una plantilla con al menos un campo con valor esperado.
3. Creá una naviera cuyo prefijo coincida con el número del BL de prueba.
4. En **BL procesados**, subí el PDF y revisá el detalle.

Sin `GEMINI_API_KEY`, el BL queda en `ERROR` por falla del servicio de lectura.

## Pruebas

| Suite | Comando | Detalle |
|---|---|---|
| Backend | `cd backend && mvn test` | Necesita Docker. Levanta un PostgreSQL 16 temporal y usa un lector simulado |
| Frontend | `cd frontend && npm test` | Simula la API |
| Compilación del frontend | `cd frontend && npm run build` | Incluye la verificación de tipos |

### Prueba con Gemini real

Esta prueba no corre con las demás. **Envía el PDF a Gemini dos veces**, y en el nivel gratuito Google puede usar el contenido para mejorar sus productos. Usá solo documentos ficticios o anonimizados.

```bash
cd backend
export GEMINI_API_KEY=...
export BL_TEST_PDF=/ruta/al/documento.pdf
mvn -Dtest=GeminiDocumentReaderLiveIT test
```

Comprueba la conexión y la estructura de la respuesta. Para comparar también los valores leídos, definí `BL_TEST_EXPECTED_NUMBER`, `BL_TEST_EXPECTED_NAME` o `BL_TEST_EXPECTED_DESCRIPTION`.

## Cambiar el contrato de la API

Los tipos del frontend se generan desde `frontend/openapi.json` ([ADR 0016](adr/0016-tipos-del-frontend-generados-desde-openapi.md)). Al cambiar un DTO:

1. Marcá con `@Nullable` los campos que puedan ser nulos.
2. Regenerá el contrato: `cd backend && mvn test -Dtest=OpenApiContractTest -Dopenapi.update=true`.
3. Regenerá los tipos: `cd frontend && npm run generate:api`.

No edites `src/api-schema.ts` a mano. Si falta algún paso, la CI falla.

## Configuración

Los valores por defecto están en `backend/src/main/resources/application.yml` o en el código. Los más útiles:

| Propiedad | Por defecto | Uso |
|---|---|---|
| `GEMINI_MODEL` (variable de entorno) | `gemini-3.8-flash` | Modelo de lectura |
| `blvalidator.documents.retention` | `7d` | Conservación de los PDF |
| `blvalidator.registration.abandoned-after` | `7d` | Plazo para borrar empresas nunca activadas |
| `blvalidator.mailbox.poll-interval` | `PT2M` | Frecuencia de sondeo de casillas |
| `blvalidator.mailbox.polling-enabled` | `true` | Permite apagar el sondeo |
| `blvalidator.notice.send-interval` | `PT1M` | Frecuencia de envío de avisos |
| `blvalidator.reading.retry-check-interval` | `PT1M` | Frecuencia de revisión de lecturas fallidas |

## Problemas frecuentes

- **El IDE no reconoce las clases:** importá `backend/pom.xml` como proyecto Maven, no la raíz.
- **`mvn test` falla con "Could not find a valid Docker environment":** Docker no está en ejecución.
- **La base rechaza la contraseña:** se fija al crear el volumen. Para cambiarla hay que recrearlo con `docker compose down -v`, que **borra los datos**.
- **El login responde 429:** se recupera un intento cada 3 minutos. En desarrollo, `DELETE FROM rate_limit_buckets;` lo destraba.
