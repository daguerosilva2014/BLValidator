# BLValidator

[![CI](https://github.com/daguerosilva2014/BLValidator/actions/workflows/ci.yml/badge.svg)](https://github.com/daguerosilva2014/BLValidator/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

[Español](README.md) · **English**

A multi-tenant web application that validates **Master Bills of Lading** (BLs), the document a shipping line issues for each shipment. It receives the PDF by email or manual upload, reads it with a vision model, and compares its data with the values the company expects.

Importers often do this check by hand, and a mistyped tax ID or tariff code can go unnoticed. BLValidator shows what was expected, what was found, and whether they match, field by field.

![BL history and the detail of a rejected BL, with expected and found values for each field](docs/img/bl-procesados.png)

<sub>Screenshots use fictitious data. The user interface and the detailed documentation are in Spanish.</sub>

## Features

- **Template-based validation:** the BL number prefix identifies the carrier, and the carrier determines the template of expected values.
- **Email ingestion:** polls IMAP mailboxes and processes each PDF attachment only once.
- **Human review:** users can reprocess failed BLs and manually approve unreadable ones. Every action is kept in the history.
- **Sender notices:** replies to the original email with the fields to correct, after a preview.
- **Failure recovery:** if the reading service is down, it retries automatically after 5, 15 and 60 minutes.
- **Multi-tenancy:** data isolated by company, `ADMIN` and `USER` roles, email invitations and password recovery.
- **Immutable audit log:** enforced by the database.

## Screenshots

**Unreadable BL: it can be reprocessed or approved manually**

![Unreadable BL: it can be reprocessed or approved manually](docs/img/bl-error.png)

**Preview of the notice to the sender, listing the fields to fix**

![Preview of the notice to the sender, listing the fields to fix](docs/img/aviso-remitente.png)

**Template with expected values and linked carriers**

![Template with expected values and linked carriers](docs/img/plantillas.png)

**Mailbox polled automatically, with SMTP for notices**

![Mailbox polled automatically, with SMTP for notices](docs/img/casillas.png)

**Company users and pending invitations**

![Company users and pending invitations](docs/img/usuarios.png)

**Audit log: who changed what, and when**

![Audit log: who changed what, and when](docs/img/auditoria.png)

## Architecture

A modular Spring Boot monolith with a separate React frontend. An ArchUnit test prevents dependency cycles between modules. The AI model **only reads** values from the document; the backend decides the result with deterministic, tested rules.

| Area | Technologies |
|---|---|
| Backend | Java 21, Spring Boot 3.3, Spring Security (JWT), Spring Data JPA, Flyway, Bucket4j |
| Database | PostgreSQL 16 |
| Frontend | React 19, TypeScript, Vite |
| Integrations | Gemini (PDF reading), IMAP and SMTP with Jakarta Mail |
| Testing | JUnit 5, Testcontainers, GreenMail, ArchUnit, Vitest, Testing Library |
| Infrastructure | Docker Compose, Caddy, GitHub Actions |

## Engineering highlights

- **Concurrency:** PDF reading runs outside database transactions, and a lock stops two people from reprocessing the same BL at once ([ADR 0003](docs/adr/0003-pdf-en-postgresql-y-candado-de-reproceso.md)).
- **Idempotent ingestion:** the BL and its attachment record are saved in one transaction, so an interrupted run does not create duplicates ([ADR 0007](docs/adr/0007-casillas-imap-e-ingesta.md)).
- **Outbox pattern:** sender notices are stored first, then sent with retries ([ADR 0009](docs/adr/0009-avisos-al-remitente-con-outbox.md)).
- **Security:** revocable JWT sessions, encrypted mailbox passwords, rate limiting stored in PostgreSQL, and sign-up that does not reveal which emails have accounts.
- **API contract:** frontend types are generated from OpenAPI and checked in CI ([ADR 0016](docs/adr/0016-tipos-del-frontend-generados-desde-openapi.md)).

All 16 architecture decision records are in [docs/adr](docs/adr/README.md).

## Run it locally

You only need Docker:

```bash
git clone https://github.com/daguerosilva2014/BLValidator.git
cd BLValidator
cp .env.prod.example .env.prod   # fill in the secrets; the file includes the command to generate each one
docker compose --env-file .env.prod -f compose.prod.yaml up -d --build
```

Open `https://localhost` and accept the local certificate. After you create a company, the activation link appears in the log:

```bash
docker compose --env-file .env.prod -f compose.prod.yaml logs backend | grep DEMO
```

`GEMINI_API_KEY` is optional. Without it, you can explore the application, but BLs end in `ERROR` because nothing can read them. Use only fictitious or anonymized documents, since PDFs are sent to Gemini.

## Tests

```bash
cd backend && mvn test                      # requires Docker
cd frontend && npm ci && npm test && npm run build
```

There are more than 230 automated tests. Backend tests run against a real PostgreSQL database with Testcontainers.

## Known limitations

- Gemini reading has not been verified with real BLs yet. Automated tests use simulated responses.
- PDF uploads are synchronous, so a slow reading service can delay the response by minutes.
- Scheduled jobs assume a single backend instance.
- Mailboxes use a username and password; OAuth2 is not supported.

## Author

**Daniel Aguero Silva**, Information Systems Engineering student · [GitHub](https://github.com/daguerosilva2014)

Released under the [MIT License](LICENSE).
