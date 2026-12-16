# ADR 0003: PDF en PostgreSQL y candado de reproceso

**Estado:** aprobado (2026-12-02). El [ADR 0011](0011-reintentos-ante-fallas-del-servicio-de-lectura.md) amplió el candado de 5 a 10 minutos.

## Contexto

Un BL en `ERROR` no tenía salida: el PDF se descartaba después de leerlo, no se podía volver a procesar y un documento ilegible nunca podía quedar aprobado. Los requisitos piden ver el PDF dentro de la empresa, reprocesar un BL en `ERROR` sin permitir dos reprocesos simultáneos, aprobar manualmente un documento ilegible registrando quién y cuándo, conservar cada intento con su significado y guardar el PDF al menos una semana.

## Decisión

- **El PDF se guarda en PostgreSQL** (`bl_documents.content BYTEA`), en una tabla aparte de `processed_bls` y con la misma clave primaria, para que los listados del historial no carguen los bytes. Se mapea como `byte[]` sin `@Lob` (con `@Lob`, Hibernate usaría large objects `oid` en PostgreSQL).
- **Retención de 7 días** con una tarea `@Scheduled` diaria (3:00) que borra los PDF con `uploaded_at` anterior al plazo (`blvalidator.documents.retention`). Solo se borra el documento: el BL y sus intentos se conservan.
- **Separar evaluar de guardar.** `PdfProcessingService.evaluate` lee y valida sin transacción (la lectura con IA puede tardar segundos). `BlProcessingService.saveNew` y `saveRetry` guardan en transacciones cortas.
- **Candado de reproceso** con la columna `processed_bls.processing_started_at`:
  1. en una transacción corta, `SELECT ... FOR UPDATE` del BL; se verifica que el último intento sea `ERROR`, que no haya otro candado vigente y que el PDF exista, y se marca el inicio;
  2. se evalúa sin transacción;
  3. `saveRetry` agrega el intento y libera el candado. Si algo falla, el candado se libera en otra transacción.

  Un candado de más de 5 minutos se considera abandonado (por ejemplo, si el servidor se reinició a mitad del reproceso).
- **Cada acción es un intento nuevo** en `validation_attempts`, con `created_by`. La aprobación manual es un intento `VALIDATED` sin campos y con `approved_manually = true`, y la base exige que todo intento aprobado manualmente sea `VALIDATED`. Los intentos anteriores no se modifican.
- **Permisos:** `ADMIN` y `USER` pueden ver el PDF, reprocesar y aprobar. Se puede reprocesar cualquier `ERROR`, y aprobar manualmente solo `DOCUMENT_UNREADABLE`.

## Alternativas consideradas

- **Sistema de archivos local:** es simple, pero el archivo y la fila de la base pueden desincronizarse, no entra en los backups de la base y no funciona con más de una instancia.
- **Almacenamiento de objetos (S3 o MinIO):** es lo indicado a gran escala, pero agrega un servicio, credenciales y una dependencia que el proyecto no necesita con PDF de pocos MB guardados 7 días.
- **Mantener la transacción abierta durante la lectura con IA:** es más simple, pero retiene una conexión y un bloqueo de fila durante decenas de segundos.
- **Bloqueo optimista (`@Version`):** detecta el conflicto recién al guardar, después de haber pagado dos lecturas con IA. El candado evita la segunda lectura.

## Consecuencias

- La base crece con los PDF (hasta 20 MB cada uno) durante 7 días. Es aceptable para el volumen esperado, pero hay que revisarlo si cambia la escala.
- Si el servidor muere en el paso 2, el BL queda bloqueado hasta 5 minutos.
- Si un reproceso lee un número de BL distinto del guardado, se conserva el original y se registra un `WARN`.
- La hora de la tarea de retención es la del servidor.
