# ADR 0012: Conservación del historial de resultados

**Estado:** aprobado (2026-12-14). No requiere código nuevo.

## Contexto

El requisito original era conservar "cada intento de procesamiento y sus resultados durante una semana", y no aclaraba qué pasaba después. El sistema borra el PDF a los 7 días (ADR 0003), pero nunca borró los BL, los intentos ni los resultados de cada campo.

Antes de programar un borrado había que decidir qué se borra, porque esos datos están relacionados:
- **`field_results` y `sender_notices`** dependen de cada intento (`validation_attempts`).
- **`ingested_attachments`** depende del BL y es lo que impide procesar dos veces el mismo adjunto de correo (ADR 0007).
- **`audit_events`** menciona al BL por id, sin clave foránea, y es inmutable (ADR 0010).

## Decisión

**Los resultados se conservan sin plazo; solo el PDF se borra a los 7 días.**
- Se conservan, sin borrado automático: el BL, todos sus intentos, el resultado de cada campo y los avisos al remitente.
- Se sigue borrando, sin cambios: el PDF (`bl_documents`), con la tarea diaria y `blvalidator.documents.retention`.
- "Una semana" pasa a ser el plazo **mínimo** de conservación, no el máximo.

Motivos:
- **Lo pesado es el PDF**, y ya se borra. Un intento con sus campos ocupa unos pocos cientos de bytes.
- **La evidencia es el valor del sistema:** ante un reclamo de la agencia semanas después, el historial muestra qué se leyó, contra qué se comparó y quién aprobó o reprocesó.
- **Borrar rompe otras garantías:** sin `ingested_attachments`, un correo marcado otra vez como no leído se volvería a procesar como nuevo, y la auditoría quedaría mencionando BL que ya no existen.

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| Borrar el BL entero una semana después de su último intento | Obliga a borrar `ingested_attachments` (vuelve el riesgo de procesar duplicados), deja auditoría que apunta a BL inexistentes y pierde la evidencia ante reclamos |
| Borrar los intentos viejos y conservar solo el último | Pierde el motivo de un rechazo ya corregido y obliga a decidir qué hacer con los avisos al remitente de esos intentos; la base igual crece |

## Consecuencias

- La base crece con cada BL, a razón de unos pocos KB por BL. Si el volumen lo hiciera necesario, se puede definir un plazo largo (por ejemplo, años) con una tarea como `DocumentRetentionJob`, decidiendo antes qué pasa con `ingested_attachments`.
- Los backups (ADR 0006) incluyen todo el historial.
- Si un cliente pidiera borrar sus datos por privacidad o por contrato, haría falta un borrado por empresa. Hoy no existe.
