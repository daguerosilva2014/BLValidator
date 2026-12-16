# Arquitectura

BLValidator es un monolito Spring Boot con una API REST, un frontend React y PostgreSQL. Autenticación, configuración, ingesta y validación comparten datos y transacciones, así que separarlas en servicios sumaría coordinación sin un beneficio concreto a esta escala.

Los motivos de cada decisión están en los [ADR](adr/README.md).

## Módulos del backend

Cada paquete de `com.blvalidator` es un módulo de negocio. `ArchitectureTest` falla si dos módulos dependen uno del otro en ciclo.

| Módulo | Responsabilidad |
|---|---|
| `auth` | Registro, login, usuarios, roles, sesiones, enlaces de un solo uso y límite de intentos |
| `client` | Empresa dueña de los datos |
| `template` | Plantillas y sus campos esperados |
| `carrier` | Navieras y búsqueda por prefijo del número de BL |
| `reading` | Interfaz `BlDocumentReader` y su adaptador para Gemini |
| `validation` | Comparación de campos y resultado del BL |
| `processing` | Coordinación de lectura, validación y guardado; reproceso, aprobación y reintentos |
| `history` | BL, intentos, resultados por campo y PDF |
| `mailbox` | Casillas de correo: cifrado de credenciales, IMAP y SMTP |
| `ingestion` | Sondeo de casillas y procesamiento de adjuntos |
| `notice` | Avisos al remitente y su envío |
| `audit` | Registro y consulta de auditoría |
| `api` | Traducción de excepciones a respuestas HTTP |
| `common` | Elementos compartidos: reloj, paginación, configuración de OpenAPI y publicación de eventos de auditoría |

## Modelo de datos

```mermaid
erDiagram
    clients ||--o{ users : tiene
    clients ||--o{ templates : configura
    clients ||--o{ carriers : configura
    clients ||--o{ mailboxes : conecta
    clients ||--o{ processed_bls : posee
    clients ||--o{ audit_events : registra
    users ||--o{ password_tokens : recibe
    templates ||--o{ template_fields : define
    templates ||--o{ carriers : "se aplica a"
    processed_bls ||--o| bl_documents : "guarda el PDF"
    processed_bls ||--o{ validation_attempts : conserva
    validation_attempts ||--o{ field_results : contiene
    validation_attempts ||--o| sender_notices : origina
    mailboxes |o--o{ ingested_attachments : recibe
    processed_bls ||--o{ ingested_attachments : "proviene de"
```

- **Historial:** cada proceso, reproceso o aprobación agrega un intento. Los anteriores no se modifican.
- **Evidencia:** `field_results` copia el valor esperado en ese momento, así que cambiar una plantilla no altera resultados pasados.
- **Conservación:** el PDF se borra a los 7 días. Los resultados se conservan sin plazo ([ADR 0012](adr/0012-conservacion-del-historial-de-resultados.md)).
- **Integridad:** la base refuerza las reglas con restricciones. Por ejemplo, una naviera no puede usar la plantilla de otra empresa.

Flyway crea y versiona el esquema. Hibernate solo comprueba que coincida con las entidades.

## Procesamiento de un BL

```mermaid
sequenceDiagram
    participant E as Subida o ingesta
    participant P as processing
    participant L as reading (Gemini)
    participant V as validation
    participant D as PostgreSQL
    E->>P: PDF y empresa
    P->>L: Leer el número de BL
    L-->>P: Número
    P->>D: Buscar naviera por prefijo y campos de su plantilla
    P->>L: Leer los campos pedidos
    L-->>P: Valores encontrados
    P->>V: Comparar esperado y encontrado
    V-->>P: Estado y resultado por campo
    P->>D: Guardar BL, PDF, intento y resultados
```

La lectura ocurre sin una transacción abierta, porque puede tardar y no debe retener una conexión a la base. El guardado final es una transacción corta.

### Resultado por campo

| Resultado | Significado |
|---|---|
| `MATCH` | Coincide, sin contar mayúsculas, espacios, puntuación ni tildes en las vocales |
| `MISMATCH` | Se encontró un valor distinto |
| `MISSING` | Se esperaba un valor y no está en el documento |

Los campos sin valor esperado no se evalúan.

### Estado del BL

| Estado | Cuándo |
|---|---|
| `VALIDATED` | Todos los campos evaluados coinciden, o una persona aprobó un documento ilegible |
| `REJECTED` | Al menos un campo no coincide o falta |
| `ERROR` | No se pudo evaluar |

Causas de `ERROR`: documento ilegible, número de BL no encontrado, naviera desconocida, plantilla sin campos evaluables o falla del servicio de lectura.

Un BL en `ERROR` se puede reprocesar. Un candado en la base impide dos reprocesos simultáneos y vence a los 10 minutos, por si el servidor se corta en el medio.

## Ingesta por correo

1. Cada 2 minutos, el sistema busca correos no leídos posteriores al alta de la casilla, hasta 20 por ciclo.
2. Cada PDF adjunto se trata como un BL independiente.
3. Si el adjunto ya se procesó (mismo correo y mismo SHA-256), se saltea.
4. El BL y el registro del adjunto se guardan en la misma transacción.
5. El correo se marca como leído cuando todos sus PDF quedaron registrados.

Si el proceso se corta entre los pasos 4 y 5, el correo se vuelve a leer, pero el paso 3 evita el duplicado.

## Tareas programadas

| Tarea | Frecuencia |
|---|---|
| Sondeo de casillas | Cada 2 minutos |
| Reintento de lecturas fallidas | Revisa cada minuto; reintenta a los 5, 15 y 60 minutos |
| Envío de avisos al remitente | Cada minuto; hasta 3 intentos |
| Limpieza de límites de intentos vencidos | Cada hora |
| Borrado de PDF de más de 7 días | Todos los días a las 3:00 |
| Borrado de empresas nunca activadas | Todos los días a las 3:30 |

## Seguridad

- **Aislamiento:** la empresa sale de la sesión, nunca de la solicitud. Un recurso de otra empresa responde 404, igual que uno inexistente.
- **Sesiones:** JWT firmado, con vencimiento de 8 horas y versión de sesión. Cambiar la contraseña, deshabilitar al usuario o cerrar todas las sesiones invalida los tokens anteriores.
- **Contraseñas de usuarios:** se guardan con BCrypt.
- **Contraseñas de casillas:** se cifran con AES-256-GCM, porque el sistema necesita recuperarlas para conectarse. La API nunca las devuelve.
- **Enlaces de un solo uso:** la base guarda solo su hash SHA-256.
- **Límite de intentos:** login, registro y recuperación responden 429 al superarlo. El estado está en PostgreSQL y sobrevive a un reinicio.
- **Servidores de correo:** siempre con TLS. Se rechazan direcciones internas para evitar SSRF.
- **Red:** en el despliegue solo Caddy publica puertos.
