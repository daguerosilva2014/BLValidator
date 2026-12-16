# ADR 0011: Reintentos ante fallas del servicio de lectura

**Estado:** aprobado e implementado (2026-12-11).

## Contexto

El 11 de diciembre de 2026, Gemini estuvo saturado durante horas:
- respondía `503` ("high demand") o tardaba más de 100 s en contestar un pedido mínimo;
- `gemini-3.8-flash` y `gemini-3.7-flash` no respondían, y `gemini-3.5-flash` también llegó al `503`.

Con el diseño anterior había dos problemas:
- **Sin diagnóstico:** `GeminiClient` cambiaba cualquier error por "No se pudo completar la solicitud a Gemini". El código HTTP se perdía y hubo que reproducir el pedido con `curl` para saber qué pasaba.
- **Sin recuperación:** el BL quedaba en `ERROR` / `READING_SERVICE_FAILED` hasta que una persona apretaba **Reprocesar**. Eso incluye los BL que llegan solos por correo: un día así, el sistema no procesa nada sin intervención humana.

## Decisión

**1. Un reintento inmediato, solo ante errores pasajeros** (`GeminiClient`):
- **Se reintentan:** 429, 500, 502, 503 y 504. Se espera 3 s y se repite una sola vez.
- **No se reintentan:** los 4xx de configuración (400, 401, 403), porque repetirlos no los arregla, y los timeouts, porque el pedido ya esperó 90 s.
- **El error dice el motivo:** "Gemini respondió 503" o "Gemini no respondió a tiempo". El log registra el código y el número de intento, pero nunca el cuerpo de la respuesta ni la clave.

**2. Un reproceso automático con esperas crecientes** (`processing/ReadingRetryJob`):
- **Cuándo corre:** una tarea `@Scheduled` cada minuto (`blvalidator.reading.retry-check-interval`).
- **Qué BL toma:** los que tienen como **último** intento una falla del servicio de lectura y todavía tienen el PDF.
- **Cuánto espera:** desde el último intento, 5, 15 o 60 minutos, según si el BL lleva 1, 2 o 3 fallas. Con 4 fallas deja de intentar y el BL queda para **Reprocesar** a mano. Cubre unos 80 minutos de caída.
- **Sin columnas nuevas:** la cantidad de fallas se cuenta con los intentos que ya se guardan.
- **Reutiliza el reproceso existente:** `BlReviewService.retryAfterServiceFailure` usa el mismo candado y los mismos pasos que **Reprocesar**.
- **Lo hace el sistema:** el intento queda sin autor, y la auditoría registra "reprocesado automáticamente" con el sistema como actor.
- **Revisión dentro del candado:** se vuelve a comprobar que el último intento siga siendo una falla del servicio. Si una persona lo reprocesó entre medio, la tarea no hace nada.
- **Un BL con problemas no frena al resto:** cada uno se procesa en su propio `try/catch`.

**3. Candado de reproceso de 10 minutos** (antes, 5). Con el reintento, un reproceso puede tardar unos 6 minutos: dos lecturas de hasta 90 s, cada una con un reintento. Un candado de 5 minutos podía vencer en mitad del trabajo y habilitar un reproceso duplicado.

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| Solo el reintento inmediato | Si la caída dura más que unos segundos, el BL igual queda trabado y alguien tiene que reprocesarlo |
| Procesamiento asíncrono completo (la subida responde al instante y un trabajador procesa en segundo plano) | Es lo más robusto, pero cambia la API (202 y consulta del estado), el frontend y los estados del BL. Queda como evolución futura |
| Spring Retry o Resilience4j | Una dependencia nueva para un solo bucle de dos intentos |
| Varios reintentos inmediatos con backoff largo | La persona que subió el PDF esperaría minutos con la pantalla bloqueada |
| Columna `next_retry_at` en `processed_bls` | Haría falta una migración; la cantidad de fallas y la fecha del último intento ya alcanzan |
| Cambiar de modelo solo cuando uno falla | Ese día también fallaban los otros, y un modelo distinto puede leer distinto: es una decisión que tiene que tomar una persona |

## Consecuencias

- Un BL afectado por una caída corta se resuelve solo. La persona ve el intento fallido y el exitoso en el historial.
- **Más consumo de la API:** como máximo 3 reprocesos automáticos por BL, y solo ante fallas del servicio.
- **La cuota diaria (429 del plan gratuito)** no se resuelve con reintentos: se agotan los 3 y el BL queda para reproceso manual.
- **La subida sigue siendo sincrónica:** con el reintento puede tardar hasta unos 3 minutos por lectura.
- **La tarea corre en cada instancia,** como las demás. Con más de una instancia haría falta ShedLock.
- **El corte de 4 fallas cuenta todo el historial del BL:** si después de agotarse una persona lo reprocesa y vuelve a fallar, la tarea no lo retoma.
