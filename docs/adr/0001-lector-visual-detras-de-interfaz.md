# ADR 0001: Lector visual de Gemini detrás de una interfaz

**Estado:** aprobado (2026-12-01).

## Contexto

El procesamiento de un BL necesita que un modelo con visión lea del PDF el número de BL y los campos de la plantilla. Existía un adaptador para OpenAI que nunca se había probado contra la API real. Para hacer pruebas se dispone de una clave de Google AI Studio con nivel gratuito. Queremos poder cambiar de proveedor sin modificar las reglas de negocio.

## Decisión

- `PdfProcessingService` depende solo de la interfaz `BlDocumentReader` (el puerto). Cada proveedor es un adaptador que la implementa y vive en su propio paquete (`reading/gemini`).
- Se reemplaza el adaptador de OpenAI por uno de Gemini y se mantiene un único adaptador.
- Se usa la **Interactions API** (`POST /v1beta/interactions`), que Google recomienda para proyectos nuevos, en lugar de `generateContent`, que sigue con soporte pero se considera *legacy*.
- Las solicitudes se envían con `store: false`, la clave en el header `x-goog-api-key` y salida JSON restringida por un schema (`response_format`).
- El modelo por defecto es `gemini-3.8-flash` (estable) y puede cambiarse con `GEMINI_MODEL`.
- `DocumentReadingException` pasa al paquete `reading`, porque representa un fallo del servicio de lectura y no depende del proveedor.

## Alternativas consideradas

- **Mantener OpenAI y Gemini con una propiedad para elegir uno:** da más flexibilidad, pero obliga a mantener y probar código que hoy no se usa y a extraer la lógica que comparten. Se descartó; agregar un adaptador cuando haga falta es barato gracias a la interfaz.
- **`generateContent`:** es estable y está muy documentada, pero las funciones nuevas de Google solo llegan a Interactions.

## Consecuencias

- Cambiar de proveedor implica escribir un adaptador nuevo y sus tests, sin tocar el procesamiento ni la validación.
- En el nivel gratuito, Google puede usar el contenido enviado para mejorar sus productos. Solo deben usarse BL ficticios o anonimizados hasta pasar a un nivel pago o elegir otro proveedor.
- Algunos detalles de la respuesta REST de Interactions (`steps[].content[].text`, valores de `status`) se tomaron de la referencia y de ejemplos. Deben confirmarse con `GeminiDocumentReaderLiveIT`.
