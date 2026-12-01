# BLValidator

Proyecto en desarrollo para validar Master Bills of Lading. Desde la interfaz web se configuran plantillas (campos esperados del Consignee y de Description of goods) y navieras (prefijo del número de BL), y se sube un BL en PDF: un modelo con visión (Gemini) lee el número y los campos, el backend los compara con la plantilla de la naviera y guarda el resultado y su historial en PostgreSQL.

**Limitaciones actuales:** no hay inicio de sesión (todo se guarda para una empresa demo, solo con el perfil `dev`), el PDF no se almacena, no hay reproceso ni aprobación manual, el historial no se elimina automáticamente y la lectura con Gemini todavía no se verificó con documentos reales.

## Ejecutar en desarrollo

Requisitos: Java 21, Maven, Docker, y Node.js 20.19 o 22.12 en adelante.

**1. Variables locales.** Crear un archivo `.env` en la raíz (está en `.gitignore`, nunca se sube):

```bash
GEMINI_API_KEY=tu-clave-de-google-ai-studio
DB_USERNAME=blvalidator
DB_PASSWORD=una-clave-local
DB_PORT=5432
DB_URL=jdbc:postgresql://localhost:5432/blvalidator
```

Si el puerto 5432 ya lo usa otro PostgreSQL, cambiá `DB_PORT` y el puerto de `DB_URL` (por ejemplo, 5435). La contraseña se fija al crear el volumen la primera vez; si la cambiás después, hay que recrear el volumen (`docker compose down -v`, que **borra los datos**).

**2. Base de datos y backend** (en una terminal, desde la raíz):

```bash
set -a; source .env; set +a
docker compose up -d
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

El perfil `dev` crea la empresa demo al arrancar. Sin ese perfil la aplicación no inicia, porque todavía no hay autenticación que indique la empresa. Flyway aplica las migraciones de `backend/src/main/resources/db/migration/`; Hibernate valida el esquema y no lo modifica.

**3. Frontend** (en otra terminal):

```bash
cd frontend
npm ci
npm run dev
```

Abrí la dirección que muestra Vite. En desarrollo, Vite reenvía `/api` al backend en `localhost:8080`, por lo que no hace falta configurar CORS.

**Prueba completa sugerida:** crear una plantilla con al menos un campo con valor esperado, crear una naviera cuyo prefijo coincida con el número del BL de prueba, ir a **BL procesados**, subir el PDF y revisar el detalle por campo. Sin `GEMINI_API_KEY`, el BL queda en `ERROR` con la causa "Falló el servicio de lectura", lo que permite probar el flujo sin consumir la API.

## Pruebas

- Backend: `cd backend && mvn test`. Usa H2 en memoria y un lector simulado; no necesita PostgreSQL ni clave de Gemini. Incluye pruebas de servicios y de la API con MockMvc.
- Frontend: `cd frontend && npm test && npm run build`. Las pruebas simulan la API con un `fetch` falso.

## API

Base `/api/v1`. Los errores devuelven `{ "message": "..." }` con 400 (datos inválidos), 404 (inexistente o de otra empresa), 409 (conflicto) o 413 (archivo de más de 20 MB).

| Método y ruta | Uso |
|---|---|
| `GET/POST /templates` | Listar plantillas con sus campos / crear plantilla |
| `POST /templates/{id}/fields` | Agregar campo |
| `PUT/DELETE /templates/{id}/fields/{fieldId}` | Editar / borrar campo |
| `GET/POST /carriers`, `PUT /carriers/{id}` | Listar, crear y editar navieras |
| `POST /processed-bls` | Subir un PDF (multipart, campo `file`) y procesarlo |
| `GET /processed-bls`, `GET /processed-bls/{id}` | Historial y detalle de un BL |

## Abrir el backend en IntelliJ IDEA

El proyecto Maven está en `backend/pom.xml`, no en la carpeta raíz. Si abriste la raíz y IntelliJ no reconoce las clases ni muestra las opciones de ejecución, abre `backend/pom.xml` desde el panel Project y selecciona **Add as Maven Project** (o **Load Maven Project**). Espera a que termine la importación. También puedes abrir directamente la carpeta `backend` como proyecto.

En **File → Project Structure → Project**, selecciona un JDK 21. Si no aparece, agrégalo desde su directorio de instalación. Para ejecutar una prueba, abre una clase de `backend/src/test/java` y usa el icono verde junto a la clase o al método. La aplicación se inicia desde `BlValidatorApplication`, pero necesita PostgreSQL, las variables `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` y `GEMINI_API_KEY` en **Environment variables**, y el perfil `dev` en **Active profiles**.

En un mapa de teclas estándar, pulsar **Shift dos veces** abre Search Everywhere; para ejecutar la acción que corresponda al contexto se usa el icono verde o el menú contextual. Los atajos pueden cambiar según el mapa de teclas configurado.

## Lector visual de Gemini

El lector visual usa la [Interactions API](https://ai.google.dev/gemini-api/docs/interactions-overview) de Gemini con el modelo `gemini-3.8-flash` por defecto. La clave se obtiene de `GEMINI_API_KEY` (se crea en Google AI Studio); el modelo puede cambiarse mediante `GEMINI_MODEL`. Las solicitudes se envían con `store: false` para que Google no conserve la interacción. No se necesita configurar la clave para ejecutar las pruebas normales: utilizan respuestas simuladas.

El procesamiento depende solo de la interfaz `BlDocumentReader`; cambiar de proveedor implica escribir otro adaptador (ver `docs/adr/0001-lector-visual-detras-de-interfaz.md`).

Para probar la API real con un archivo local, desde `backend` configura las variables y ejecuta la prueba de integración explícitamente:

```bash
read -rsp 'Clave de Gemini: ' GEMINI_API_KEY; printf '\n'; export GEMINI_API_KEY
export BL_TEST_PDF=/ruta/al/documento.pdf
mvn -Dtest=GeminiDocumentReaderLiveIT test
```

Esta prueba **envía el PDF a Gemini dos veces**. En el nivel gratuito no genera cargos, pero tiene límites de uso y **Google puede usar el contenido enviado para mejorar sus productos**: usa solo documentos ficticios o anonimizados. Comprueba la conexión y la estructura de las respuestas. Para comparar opcionalmente los valores leídos con datos que ya conozcas, configura antes `BL_TEST_EXPECTED_NUMBER`, `BL_TEST_EXPECTED_NAME` o `BL_TEST_EXPECTED_DESCRIPTION`; sin esas variables no se verifica la exactitud de los valores. Nunca agregues la clave al código ni al repositorio.
