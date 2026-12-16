# API REST

El contrato completo está en [`frontend/openapi.json`](../frontend/openapi.json), generado desde el código y verificado en la CI. Este documento lo resume.

- **Base:** `/api/v1`
- **Autenticación:** `Authorization: Bearer <token>` en todas las rutas, salvo las marcadas como públicas
- **Empresa:** se obtiene de la sesión; no se envía en la solicitud

## Cuentas y sesiones

| Método y ruta | Acceso | Uso |
|---|---|---|
| `POST /auth/register` | Pública | Registra una empresa con `{ companyName, email }` y envía un enlace de activación de 24 horas. Siempre responde 204 |
| `POST /auth/login` | Pública | Inicia sesión y devuelve `{ token, account }` |
| `POST /auth/password-recovery` | Pública | Pide un enlace de recuperación. Siempre responde 204 |
| `POST /auth/password-reset` | Pública | Elige la contraseña con un enlace de alta, invitación o recuperación |
| `GET /auth/me` | Autenticada | Cuenta actual |
| `POST /auth/logout-all` | Autenticada | Invalida todas las sesiones propias |
| `GET /users` | `ADMIN` | Lista los usuarios de la empresa |
| `POST /users` | `ADMIN` | Invita a un usuario |
| `PUT /users/{id}/status` | `ADMIN` | Habilita o deshabilita a un usuario |

El registro y la recuperación responden igual exista o no la cuenta, para no revelar qué emails están registrados.

## Configuración

| Método y ruta | Acceso | Uso |
|---|---|---|
| `GET /templates` | Autenticada | Lista las plantillas con sus campos |
| `POST /templates` | Autenticada | Crea una plantilla |
| `POST /templates/{id}/fields` | Autenticada | Agrega un campo |
| `PUT /templates/{id}/fields/{fieldId}` | Autenticada | Edita un campo |
| `DELETE /templates/{id}/fields/{fieldId}` | Autenticada | Borra un campo |
| `GET /carriers` | Autenticada | Lista las navieras |
| `POST /carriers` | `ADMIN` | Crea una naviera |
| `PUT /carriers/{id}` | `ADMIN` | Edita una naviera |
| `GET /mailboxes` | `ADMIN` | Lista las casillas con el resultado del último sondeo |
| `POST /mailboxes` | `ADMIN` | Crea una casilla |
| `PUT /mailboxes/{id}` | `ADMIN` | Reemplaza los datos de una casilla. Si se omite la contraseña, conserva la guardada |
| `DELETE /mailboxes/{id}` | `ADMIN` | Borra una casilla |
| `POST /mailboxes/{id}/connection-test` | `ADMIN` | Prueba la conexión. Siempre responde 200 con `{ success, message }` |

Una casilla usa IMAPS (puerto 993 por defecto). Para avisar al remitente necesita también un servidor SMTPS (465 por defecto), con las mismas credenciales.

## BL procesados

| Método y ruta | Uso |
|---|---|
| `POST /processed-bls` | Sube y procesa un PDF de hasta 20 MB (`multipart/form-data`, campo `file`) |
| `GET /processed-bls` | Historial paginado, con el último intento de cada BL |
| `GET /processed-bls/{id}` | Detalle de un BL con todos sus intentos |
| `GET /processed-bls/{id}/document` | PDF original; 404 si ya se borró |
| `POST /processed-bls/{id}/reprocess` | Vuelve a leer y validar un BL en `ERROR` |
| `POST /processed-bls/{id}/approve` | Aprueba a mano un documento ilegible |
| `GET /processed-bls/{id}/sender-notice-preview` | Vista previa del aviso al remitente |
| `POST /processed-bls/{id}/sender-notices` | Pide el envío del aviso; responde 202 |
| `GET /processed-bls/{id}/sender-notices` | Avisos del BL y su estado: `PENDING`, `SENT` o `FAILED` |

Cualquier usuario autenticado puede usar estas rutas.

### Filtros del historial

| Parámetro | Valor |
|---|---|
| `page`, `size` | Página desde 0 y tamaño de 1 a 100 (20 por defecto) |
| `status` | `VALIDATED`, `REJECTED` o `ERROR`, según el último intento |
| `source` | `UPLOAD` o `EMAIL` |
| `blNumber` | Texto contenido en el número, sin distinguir mayúsculas |
| `from`, `to` | Instantes ISO 8601 del último intento; `from` se incluye y `to` no |

La respuesta tiene la forma `{ items, page, size, totalItems, totalPages }`.

## Auditoría

| Método y ruta | Acceso | Uso |
|---|---|---|
| `GET /audit-events` | `ADMIN` | Eventos de la empresa, del más reciente al más antiguo. Acepta `page`, `size` (hasta 100) y `area`: `ACCOUNT`, `CONFIGURATION` o `BL` |

## Errores

Los errores siguen RFC 9457 (*Problem Details*), con `Content-Type: application/problem+json`. `detail` contiene el mensaje para la persona:

```json
{
  "type": "about:blank",
  "title": "Unauthorized",
  "status": 401,
  "detail": "La sesión no es válida o venció. Iniciá sesión nuevamente.",
  "instance": "/api/v1/templates"
}
```

| Código | Significado |
|---|---|
| 400 | Datos inválidos |
| 401 | Credenciales incorrectas o sesión inválida |
| 403 | El rol no alcanza |
| 404 | El recurso no existe o es de otra empresa |
| 409 | La acción no es posible en el estado actual, o el recurso está duplicado |
| 413 | El archivo supera los 20 MB |
| 429 | Demasiados intentos |
