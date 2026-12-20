# BLValidator

[![CI](https://github.com/daguerosilva2014/BLValidator/actions/workflows/ci.yml/badge.svg)](https://github.com/daguerosilva2014/BLValidator/actions/workflows/ci.yml)
[![Licencia: MIT](https://img.shields.io/badge/licencia-MIT-blue.svg)](LICENSE)

**Español** · [English](README.en.md)

Aplicación web multiempresa que valida **Master Bills of Lading** (BL), el documento que emite una naviera por cada embarque. Recibe el PDF por correo o subido a mano, lee sus datos con un modelo de visión y los compara con los valores que la empresa espera.

Las empresas importadoras suelen hacer esta revisión a mano. Un CUIT o una posición arancelaria mal escritos pueden pasar inadvertidos. BLValidator muestra, campo por campo, qué se esperaba, qué se encontró y si coincide.

![Historial de BL y detalle de un BL rechazado, con el valor esperado y el encontrado de cada campo](docs/img/bl-procesados.png)

<sub>Las capturas usan datos ficticios.</sub>

## Funcionalidades

- **Validación por plantilla:** el prefijo del número de BL identifica la naviera, y la naviera define la plantilla de valores esperados. La comparación ignora mayúsculas, espacios, puntuación y tildes.
- **Ingesta por correo:** revisa casillas IMAP y procesa cada PDF adjunto una sola vez.
- **Revisión humana:** un BL con error se puede reprocesar, y uno ilegible se puede aprobar a mano. Cada acción queda en el historial con su autor.
- **Aviso al remitente:** responde al correo original con los campos a corregir, después de una vista previa.
- **Recuperación ante fallas:** si el servicio de lectura se cae, reintenta solo a los 5, 15 y 60 minutos.
- **Multiempresa:** datos aislados por empresa, roles `ADMIN` y `USER`, invitaciones y recuperación de contraseña por correo.
- **Auditoría inmutable:** registra quién cambió qué y cuándo. La base rechaza modificar o borrar eventos.

## Capturas

**BL ilegible: se puede reprocesar o aprobar a mano**

![BL ilegible: se puede reprocesar o aprobar a mano](docs/img/bl-error.png)

**Vista previa del aviso al remitente con los campos a corregir**

![Vista previa del aviso al remitente con los campos a corregir](docs/img/aviso-remitente.png)

**Plantilla con los valores esperados y las navieras asociadas**

![Plantilla con los valores esperados y las navieras asociadas](docs/img/plantillas.png)

**Casilla de correo que se revisa sola, con SMTP para los avisos**

![Casilla de correo que se revisa sola, con SMTP para los avisos](docs/img/casillas.png)

**Usuarios de la empresa e invitaciones pendientes**

![Usuarios de la empresa e invitaciones pendientes](docs/img/usuarios.png)

**Auditoría: quién cambió qué y cuándo**

![Auditoría: quién cambió qué y cuándo](docs/img/auditoria.png)

## Arquitectura

Es un monolito Spring Boot organizado por módulos de negocio, con un frontend React separado. Un test de ArchUnit impide que aparezcan ciclos entre módulos.

```mermaid
flowchart LR
    U[Navegador] -->|HTTPS| C[Caddy]
    C -->|archivos estáticos| R[React]
    C -->|"/api"| B[Spring Boot]
    B --> P[(PostgreSQL)]
    B -->|lee el PDF| G[Gemini]
    M[Casillas IMAP] -->|adjuntos PDF| B
    B -->|avisos y enlaces| S[SMTP]
```

El modelo de IA **solo lee** los valores del documento. El backend decide el resultado con reglas deterministas y probadas.

Los módulos, el modelo de datos y los flujos están en [docs/arquitectura.md](docs/arquitectura.md).

## Stack

| Área | Tecnologías |
|---|---|
| Backend | Java 21, Spring Boot 3.3, Spring Security (JWT), Spring Data JPA, Flyway, Bucket4j |
| Base de datos | PostgreSQL 16 |
| Frontend | React 19, TypeScript, Vite |
| Integraciones | Gemini (lectura de PDF), IMAP y SMTP con Jakarta Mail |
| Pruebas | JUnit 5, Testcontainers, GreenMail, ArchUnit, Vitest, Testing Library |
| Infraestructura | Docker Compose, Caddy, GitHub Actions |

## Decisiones técnicas

Las decisiones importantes están registradas en [16 ADR](docs/adr/README.md), con sus alternativas y consecuencias. Algunas para empezar:

| Problema | Solución | ADR |
|---|---|---|
| La lectura con IA tarda segundos y no debe retener una conexión a la base ni ejecutarse dos veces | Lectura fuera de la transacción y candado de reproceso en la base | [0003](docs/adr/0003-pdf-en-postgresql-y-candado-de-reproceso.md) |
| Un correo no debe procesarse dos veces, aunque el sistema se corte a la mitad | Ingesta idempotente: el BL y el registro del adjunto se guardan en la misma transacción | [0007](docs/adr/0007-casillas-imap-e-ingesta.md) |
| Un aviso no debe perderse si falla el SMTP, ni pedirse dos veces para el mismo resultado | Patrón *outbox* con reintentos y clave única por resultado | [0009](docs/adr/0009-avisos-al-remitente-con-outbox.md) |
| No puede quedar un cambio sin auditar | Evento sincrónico guardado en la misma transacción que el cambio | [0010](docs/adr/0010-auditoria-con-eventos-en-la-misma-transaccion.md) |
| El registro no debe revelar qué emails tienen cuenta | Misma respuesta en todos los casos y verificación por correo | [0015](docs/adr/0015-verificacion-del-alta-por-correo.md) |
| Los tipos del frontend no deben desincronizarse de la API | Tipos generados desde OpenAPI y verificados en la CI | [0016](docs/adr/0016-tipos-del-frontend-generados-desde-openapi.md) |

## Probarlo en local

Solo hace falta Docker:

```bash
git clone https://github.com/daguerosilva2014/BLValidator.git
cd BLValidator
cp .env.prod.example .env.prod   # completá las claves; el archivo trae el comando para generar cada una
docker compose --env-file .env.prod -f compose.prod.yaml up -d --build
```

Abrí `https://localhost` y aceptá el certificado local. Al crear una empresa, el enlace de activación aparece en el log:

```bash
docker compose --env-file .env.prod -f compose.prod.yaml logs backend | grep DEMO
```

`GEMINI_API_KEY` es opcional. Sin ella se puede recorrer la aplicación, pero los BL quedan en `ERROR` porque no hay quién los lea. Usá solo documentos ficticios o anonimizados: el PDF se envía a Gemini.

Para trabajar sobre el código, seguí la [guía de desarrollo](docs/desarrollo.md).

## Pruebas

```bash
cd backend && mvn test                      # necesita Docker
cd frontend && npm ci && npm test && npm run build
```

Son más de 230 pruebas automáticas. Las del backend corren contra un PostgreSQL real con Testcontainers e incluyen casos de concurrencia, aislamiento entre empresas y correo con un servidor IMAP/SMTP en memoria. La CI ejecuta las dos suites en cada push y pull request a `master`.

## Limitaciones conocidas

- La lectura con Gemini todavía no se verificó con BL reales. Las pruebas automáticas usan respuestas simuladas.
- La subida de un PDF es sincrónica: si el servicio de lectura está lento, la respuesta puede tardar minutos.
- Está pensado para una sola instancia del backend, porque las tareas programadas no se coordinan entre instancias.
- Las casillas se conectan con usuario y contraseña. No hay soporte para OAuth2.

## Documentación

- [Arquitectura](docs/arquitectura.md): módulos, modelo de datos, flujos y seguridad
- [API REST](docs/api.md): endpoints, permisos y errores
- [Desarrollo](docs/desarrollo.md): entorno local, configuración y contrato de la API
- [Despliegue](docs/despliegue.md): servidor, HTTPS y backups
- [Decisiones de arquitectura (ADR)](docs/adr/README.md)

## Autor

**Daniel Aguero Silva**, estudiante de Ingeniería en Sistemas · [GitHub](https://github.com/daguerosilva2014)

Distribuido bajo la licencia [MIT](LICENSE).
