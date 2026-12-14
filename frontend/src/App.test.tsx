// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import App from './App'
import type {
  Account,
  Attempt,
  AuditEvent,
  BlHistory,
  Carrier,
  Mailbox,
  SenderNotice,
  Template,
  UserSummary,
} from './types'

// Backend falso en memoria: responde las mismas rutas y errores que la API real.
type FakeBackend = {
  templates: Template[]
  carriers: Carrier[]
  bls: BlHistory[]
  users: UserSummary[]
  mailboxes: Mailbox[]
  // Último cuerpo recibido en PUT /mailboxes/{id}, para verificar qué se envió.
  lastMailboxUpdate?: Record<string, unknown>
  // token -> cuenta; borrar una entrada simula una sesión invalidada en el servidor.
  sessions: Record<string, Account>
  uploadResult?: BlHistory
  // Avisos al remitente por BL; noticeError simula un 409 de la vista previa (por ejemplo, casilla sin SMTP).
  senderNotices: Record<string, SenderNotice[]>
  noticeError?: string
  auditEvents: AuditEvent[]
  // Último cuerpo recibido en POST /auth/register.
  lastRegistration?: Record<string, unknown>
  // Parámetros del último GET /processed-bls, para verificar qué filtros se enviaron.
  lastHistoryQuery?: URLSearchParams
  down: boolean
}

const admin: Account = {
  userId: 'u-admin',
  email: 'admin@ejemplo.com',
  role: 'ADMIN',
  clientId: 'c1',
  clientName: 'Importadora Demo',
}
const operator: Account = { ...admin, userId: 'u-user', email: 'user@ejemplo.com', role: 'USER' }
const PUBLIC_PATHS = ['/auth/login', '/auth/register', '/auth/password-recovery', '/auth/password-reset']

let backend: FakeBackend
let nextId = 0

function json(status: number, body?: unknown) {
  return Promise.resolve(
    new Response(body === undefined ? null : JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  )
}

function attempt(overrides: Partial<Attempt> = {}): Attempt {
  return {
    id: 'a0',
    createdAt: '2026-12-01T10:00:00Z',
    status: 'VALIDATED',
    errorReason: null,
    fields: [],
    createdByEmail: 'user@ejemplo.com',
    approvedManually: false,
    ...overrides,
  }
}

async function fakeFetch(input: string, init: RequestInit = {}) {
  if (backend.down) throw new TypeError('Failed to fetch')
  const method = init.method ?? 'GET'
  const url = new URL(input.replace('/api/v1', ''), 'http://localhost')
  const path = url.pathname
  const body =
    typeof init.body === 'string' ? JSON.parse(init.body) : undefined
  let match: RegExpMatchArray | null

  if (!PUBLIC_PATHS.includes(path)) {
    const token = new Headers(init.headers).get('Authorization')?.replace('Bearer ', '')
    if (!token || !backend.sessions[token]) {
      return json(401, { detail: 'La sesión no es válida o venció. Iniciá sesión nuevamente.' })
    }
  }
  if (method === 'POST' && path === '/auth/login') {
    const account = [admin, operator].find((a) => a.email === body.email)
    if (!account || body.password !== 'contraseña-correcta') {
      return json(401, { detail: 'El email o la contraseña son incorrectos' })
    }
    backend.sessions[`token-${account.userId}`] = account
    return json(200, { token: `token-${account.userId}`, account })
  }
  // Como la API real: 204 sin sesión; el enlace para elegir la contraseña llega por correo.
  if (method === 'POST' && path === '/auth/register') {
    backend.lastRegistration = body
    return json(204)
  }
  if (method === 'POST' && path === '/auth/logout-all') {
    // El servidor invalida todas las sesiones de la cuenta.
    backend.sessions = {}
    return json(204)
  }
  if (method === 'POST' && path === '/auth/password-recovery') return json(204)
  if (method === 'POST' && path === '/auth/password-reset') {
    return body.token === 'enlace-valido'
      ? json(204)
      : json(400, { detail: 'El enlace no es válido o venció' })
  }
  if (method === 'GET' && path === '/auth/me') {
    const token = new Headers(init.headers).get('Authorization')!.replace('Bearer ', '')
    return json(200, backend.sessions[token])
  }
  if (method === 'GET' && path === '/users') return json(200, backend.users)
  if (method === 'POST' && path === '/users') {
    const user = { id: `u${++nextId}`, email: body.email, role: body.role, enabled: true, pending: true }
    backend.users.push(user)
    return json(201, user)
  }

  if (method === 'GET' && path === '/templates') return json(200, backend.templates)
  if (method === 'POST' && path === '/templates') {
    const template = { id: `t${++nextId}`, name: body.name, fields: [] }
    backend.templates.push(template)
    return json(201, template)
  }
  if ((match = path.match(/^\/templates\/([^/]+)\/fields(?:\/([^/]+))?$/))) {
    const template = backend.templates.find((t) => t.id === match![1])
    if (!template) return json(404, { detail: 'La plantilla no está disponible' })
    if (method === 'POST') {
      const field = { id: `f${++nextId}`, ...body }
      template.fields.push(field)
      return json(201, field)
    }
    if (method === 'PUT') {
      template.fields = template.fields.map((f) =>
        f.id === match![2] ? { id: f.id, ...body } : f,
      )
      return json(200, { id: match[2], ...body })
    }
    if (method === 'DELETE') {
      template.fields = template.fields.filter((f) => f.id !== match![2])
      return json(204)
    }
  }
  if (method === 'GET' && path === '/carriers') return json(200, backend.carriers)
  if ((match = path.match(/^\/carriers(?:\/([^/]+))?$/))) {
    const prefix = body.prefix.toUpperCase()
    const overlaps = backend.carriers.some(
      (c) =>
        c.id !== match![1] &&
        (c.prefix.startsWith(prefix) || prefix.startsWith(c.prefix)),
    )
    if (overlaps) {
      return json(400, { detail: 'El prefijo ya existe o se superpone con otro' })
    }
    const carrier = { id: match[1] ?? `c${++nextId}`, ...body, prefix }
    backend.carriers = match[1]
      ? backend.carriers.map((c) => (c.id === match![1] ? carrier : c))
      : [...backend.carriers, carrier]
    return json(match[1] ? 200 : 201, carrier)
  }
  if (method === 'GET' && path === '/mailboxes') return json(200, backend.mailboxes)
  if (method === 'POST' && path === '/mailboxes') {
    if (!body.password) return json(400, { detail: 'La contraseña de la casilla es obligatoria' })
    const { password: _password, ...data } = body
    const mailbox: Mailbox = {
      id: `m${++nextId}`,
      ...data,
      connectedAt: '2026-12-03T10:00:00Z',
      lastCheckedAt: null,
      lastError: null,
      smtpHost: data.smtpHost ?? null,
      smtpPort: data.smtpPort ?? null,
    }
    backend.mailboxes.push(mailbox)
    return json(201, mailbox)
  }
  if ((match = path.match(/^\/mailboxes\/([^/]+)(\/connection-test)?$/))) {
    const mailbox = backend.mailboxes.find((m) => m.id === match![1])
    if (!mailbox) return json(404, { detail: 'La casilla no está disponible' })
    if (match[2]) {
      return json(
        200,
        mailbox.host === 'imap.ejemplo.com'
          ? { success: true, message: 'Conexión exitosa' }
          : { success: false, message: 'No se pudo conectar al servidor: revisá el host y el puerto' },
      )
    }
    if (method === 'PUT') {
      backend.lastMailboxUpdate = body
      const { password: _password, ...data } = body
      // Como el backend: si no viene smtpHost, la casilla queda sin SMTP.
      Object.assign(mailbox, { smtpHost: null, smtpPort: null }, data)
      return json(200, mailbox)
    }
    if (method === 'DELETE') {
      backend.mailboxes = backend.mailboxes.filter((m) => m.id !== mailbox.id)
      return json(204)
    }
  }
  if (method === 'GET' && path === '/audit-events') {
    const page = Number(url.searchParams.get('page') ?? 0)
    const size = Number(url.searchParams.get('size') ?? 50)
    const area = url.searchParams.get('area')
    const events = backend.auditEvents.filter((e) => !area || e.area === area)
    return json(200, {
      items: events.slice(page * size, (page + 1) * size),
      page,
      size,
      totalItems: events.length,
      totalPages: Math.ceil(events.length / size),
    })
  }
  if (method === 'GET' && path === '/processed-bls') {
    const page = Number(url.searchParams.get('page') ?? 0)
    const size = Number(url.searchParams.get('size') ?? 20)
    backend.lastHistoryQuery = url.searchParams
    // Las fechas no se filtran acá: se verifica qué instantes envía la interfaz.
    const status = url.searchParams.get('status')
    const source = url.searchParams.get('source')
    const number = url.searchParams.get('blNumber')?.toLowerCase()
    const matching = backend.bls.filter((bl) => {
      const latest = bl.attempts.at(-1)!
      return (
        (!status || latest.status === status) &&
        (!source || bl.source === source) &&
        (!number || (bl.blNumber ?? '').toLowerCase().includes(number))
      )
    })
    const summaries = matching.map((bl) => {
      const latest = bl.attempts.at(-1)!
      return {
        blId: bl.blId,
        blNumber: bl.blNumber,
        processedAt: latest.createdAt,
        status: latest.status,
        errorReason: latest.errorReason,
        source: bl.source,
      }
    })
    return json(200, {
      items: summaries.slice(page * size, (page + 1) * size),
      page,
      size,
      totalItems: summaries.length,
      totalPages: Math.ceil(summaries.length / size),
    })
  }
  if (method === 'POST' && path === '/processed-bls') {
    // Simula a Caddy cortando un archivo grande: 413 sin cuerpo.
    if (!backend.uploadResult) return Promise.resolve(new Response(null, { status: 413 }))
    backend.bls.push(backend.uploadResult!)
    return json(201, backend.uploadResult)
  }
  if ((match = path.match(/^\/processed-bls\/([^/]+)\/(reprocess|approve|document)$/))) {
    const bl = backend.bls.find((b) => b.blId === match![1])
    if (!bl) return json(404, { detail: 'El BL no está disponible' })
    const latest = bl.attempts.at(-1)!
    if (match[2] === 'document') {
      // Cuerpo como texto y no como Blob: el Blob de jsdom no es el de Node, y el Response de Node 22
      // (undici) lo rechaza. En Node 26 pasaba, y por eso el test solo fallaba en la CI.
      return bl.documentAvailable
        ? Promise.resolve(
            new Response('%PDF-1.4', { status: 200, headers: { 'Content-Type': 'application/pdf' } }),
          )
        : json(404, { detail: 'El documento no está disponible' })
    }
    if (match[2] === 'reprocess') {
      if (latest.status !== 'ERROR') {
        return json(409, { detail: 'Solo se puede reprocesar un BL en ERROR' })
      }
      bl.attempts.push(attempt({ id: `a${++nextId}`, createdByEmail: admin.email }))
      return json(200, bl)
    }
    if (latest.errorReason !== 'DOCUMENT_UNREADABLE') {
      return json(409, { detail: 'Solo se puede aprobar manualmente un BL con documento ilegible' })
    }
    bl.attempts.push(
      attempt({ id: `a${++nextId}`, createdByEmail: admin.email, approvedManually: true }),
    )
    return json(200, bl)
  }
  if ((match = path.match(/^\/processed-bls\/([^/]+)\/(sender-notices|sender-notice-preview)$/))) {
    const bl = backend.bls.find((b) => b.blId === match![1])
    if (!bl) return json(404, { detail: 'El BL no está disponible' })
    const latest = bl.attempts.at(-1)!
    const notices = backend.senderNotices[bl.blId] ?? []
    const kind = latest.status === 'REJECTED' ? 'CORRECTION' : 'UNREADABLE'
    if (match[2] === 'sender-notice-preview') {
      if (backend.noticeError) return json(409, { detail: backend.noticeError })
      return json(200, {
        kind,
        recipient: bl.receivedFrom,
        subject: 'Re: BL para revisar',
        body: 'Hola:\n\nRevisamos el BL y encontramos diferencias.',
      })
    }
    if (method === 'GET') return json(200, notices)
    const existing = notices.find((n) => n.attemptId === latest.id)
    if (existing && existing.status !== 'FAILED') {
      return json(409, { detail: 'Ya se pidió un aviso para este resultado' })
    }
    const notice: SenderNotice = {
      id: `n${++nextId}`,
      attemptId: latest.id,
      kind,
      status: 'PENDING',
      recipient: bl.receivedFrom!,
      subject: 'Re: BL para revisar',
      requestedAt: '2026-12-04T10:00:00Z',
      sendAttempts: 0,
      nextAttemptAt: '2026-12-04T10:00:00Z',
      sentAt: null,
      lastError: null,
    }
    backend.senderNotices[bl.blId] = [notice, ...notices.filter((n) => n !== existing)]
    return json(202, notice)
  }
  if ((match = path.match(/^\/processed-bls\/([^/]+)$/))) {
    const bl = backend.bls.find((b) => b.blId === match![1])
    return bl ? json(200, bl) : json(404, { detail: 'El BL no está disponible' })
  }
  return json(500)
}

beforeEach(() => {
  nextId = 0
  window.history.replaceState(null, '', '/')
  sessionStorage.clear()
  // Por defecto los tests empiezan con un ADMIN que ya inició sesión.
  sessionStorage.setItem('blvalidator.token', 'token-u-admin')
  backend = {
    down: false,
    bls: [],
    mailboxes: [],
    senderNotices: {},
    auditEvents: [],
    users: [
      { id: admin.userId, email: admin.email, role: 'ADMIN', enabled: true, pending: false },
    ],
    sessions: { 'token-u-admin': admin },
    templates: [
      {
        id: 'general',
        name: 'Instrucción general',
        fields: [
          {
            id: 'nombre',
            section: 'CONSIGNEE',
            name: 'Nombre',
            expectedValue: 'Empresa Ejemplo S.A.',
          },
        ],
      },
      { id: 'alternativa', name: 'Instrucción alternativa', fields: [] },
    ],
    carriers: [
      {
        id: 'atl',
        name: 'Naviera del Atlántico',
        prefix: 'ATL',
        templateId: 'general',
      },
    ],
  }
  vi.stubGlobal('fetch', vi.fn(fakeFetch))
})

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

async function renderLoaded() {
  render(<App />)
  await screen.findByRole('heading', { name: 'Instrucción general' })
}

describe('configuración de plantillas y navieras', () => {
  it('carga las plantillas desde la API', async () => {
    await renderLoaded()
    expect(screen.getByText('Empresa Ejemplo S.A.')).toBeTruthy()
    expect(screen.getByText('Importadora Demo')).toBeTruthy()
    const [, init] = vi.mocked(fetch).mock.calls.find(([url]) => url === '/api/v1/templates')!
    expect(new Headers(init!.headers).get('Authorization')).toBe('Bearer token-u-admin')
  })

  it('muestra un error claro si el backend no responde y permite reintentar', async () => {
    backend.down = true
    render(<App />)
    expect(await screen.findByText(/No se pudo conectar con el servidor/)).toBeTruthy()

    backend.down = false
    fireEvent.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(
      await screen.findByRole('heading', { name: 'Instrucción general' }),
    ).toBeTruthy()
  })

  it('crea una plantilla y le agrega un campo', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'Nueva plantilla' }))
    fireEvent.change(screen.getByLabelText('Nombre de la plantilla'), {
      target: { value: 'Plantilla de prueba' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Crear plantilla' }))
    expect(
      await screen.findByRole('heading', { name: 'Plantilla de prueba' }),
    ).toBeTruthy()

    fireEvent.click(screen.getByRole('button', { name: 'Agregar campo' }))
    fireEvent.change(screen.getByLabelText('Nombre del campo'), {
      target: { value: 'Referencia' },
    })
    fireEvent.change(screen.getByLabelText('Valor esperado'), {
      target: { value: 'Dato de ejemplo' },
    })
    const form = screen.getByLabelText('Nombre del campo').closest('form')!
    fireEvent.click(within(form).getByRole('button', { name: 'Agregar campo' }))
    expect(await screen.findByText('Dato de ejemplo')).toBeTruthy()
    expect(backend.templates.at(-1)!.fields).toHaveLength(1)
  })

  it('edita un campo existente', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'Editar campo Nombre' }))
    fireEvent.change(screen.getByLabelText('Valor esperado'), {
      target: { value: 'Nuevo valor' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    expect(await screen.findByText('Nuevo valor')).toBeTruthy()
    expect(screen.queryByText('Empresa Ejemplo S.A.')).toBeNull()
  })

  it('cierra la edición si se elimina el campo que se estaba editando', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'Editar campo Nombre' }))
    fireEvent.click(screen.getByRole('button', { name: 'Eliminar campo Nombre' }))
    await waitFor(() =>
      expect(screen.queryByText('Empresa Ejemplo S.A.')).toBeNull(),
    )
    expect(screen.queryByRole('button', { name: 'Guardar cambios' })).toBeNull()
  })

  it('edita una naviera sin rechazar su propio prefijo', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'Navieras' }))
    const row = screen.getByText('Naviera del Atlántico').closest('tr')!
    fireEvent.click(within(row).getByRole('button', { name: 'Editar' }))
    fireEvent.change(screen.getByLabelText('Nombre'), {
      target: { value: 'Naviera editada' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    expect(await screen.findByText('Naviera editada')).toBeTruthy()
  })

  it('muestra el mensaje del backend al rechazar un prefijo superpuesto', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'Navieras' }))
    fireEvent.click(screen.getByRole('button', { name: 'Nueva naviera' }))
    fireEvent.change(screen.getByLabelText('Nombre'), {
      target: { value: 'Naviera prueba' },
    })
    fireEvent.change(screen.getByLabelText('Prefijo del BL'), {
      target: { value: 'ATLZ' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Agregar naviera' }))
    expect(
      await screen.findByText('El prefijo ya existe o se superpone con otro'),
    ).toBeTruthy()
    expect(screen.queryByText('Naviera prueba')).toBeNull()
  })

  it('conserva la plantilla seleccionada al volver de navieras', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: /Instrucción alternativa/ }))
    fireEvent.click(screen.getByRole('button', { name: 'Navieras' }))
    fireEvent.click(screen.getByRole('button', { name: 'Volver a plantillas' }))
    expect(
      screen.getByRole('heading', { name: 'Instrucción alternativa' }),
    ).toBeTruthy()
  })

  it('filtra la lista de plantillas', async () => {
    await renderLoaded()
    fireEvent.change(screen.getByLabelText('Buscar plantilla'), {
      target: { value: 'alternativa' },
    })
    expect(
      screen.getByRole('button', { name: /Instrucción alternativa/ }),
    ).toBeTruthy()
    expect(screen.queryByRole('button', { name: /Instrucción general/ })).toBeNull()
  })
})

describe('BL procesados', () => {
  function uploadPdf() {
    const input = screen.getByLabelText('Documento PDF')
    const file = new File(['%PDF-1.4'], 'bl.pdf', { type: 'application/pdf' })
    fireEvent.change(input, { target: { files: [file] } })
    fireEvent.click(screen.getByRole('button', { name: 'Validar BL' }))
  }

  it('sube un PDF y muestra el resultado de cada campo', async () => {
    backend.uploadResult = {
      blId: 'bl1',
      blNumber: 'ATL123',
      attempts: [
        {
          id: 'a1',
          createdAt: '2026-12-01T10:00:00Z',
          status: 'REJECTED',
          errorReason: null,
          fields: [
            {
              section: 'CONSIGNEE',
              name: 'Nombre',
              expectedValue: 'Empresa Ejemplo S.A.',
              foundValue: 'Empresa Ejemplo',
              result: 'MISMATCH',
            },
            {
              section: 'DESCRIPTION_OF_GOODS',
              name: 'Carga',
              expectedValue: 'Café',
              foundValue: null,
              result: 'MISSING',
            },
          ],
          createdByEmail: admin.email,
          approvedManually: false,
        },
      ],
      documentAvailable: true,
      documentRetentionDays: 7,
      source: 'UPLOAD',
      receivedFrom: null,
    }
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'BL procesados' }))
    expect(await screen.findByText('Todavía no se procesó ningún BL.')).toBeTruthy()

    uploadPdf()

    const detail = await screen.findByRole('region', { name: 'Detalle del BL' })
    expect(await within(detail).findByRole('heading', { name: 'ATL123' })).toBeTruthy()
    expect(within(detail).getByText('Empresa Ejemplo')).toBeTruthy()
    expect(within(detail).getByText('No coincide')).toBeTruthy()
    expect(within(detail).getByText('No encontrado')).toBeTruthy()
    expect(within(detail).getByText('Falta')).toBeTruthy()
    const list = screen.getByRole('region', { name: 'Lista de BL procesados' })
    expect(await within(list).findByText('ATL123')).toBeTruthy()
  })

  it('explica un fallo del servicio de lectura sin mostrar campos', async () => {
    backend.bls = [
      {
        blId: 'bl2',
        blNumber: null,
        attempts: [
          {
            id: 'a2',
            createdAt: '2026-12-01T11:00:00Z',
            status: 'ERROR',
            errorReason: 'READING_SERVICE_FAILED',
            fields: [],
            createdByEmail: null,
            approvedManually: false,
          },
        ],
        documentAvailable: true,
        documentRetentionDays: 7,
        source: 'UPLOAD',
        receivedFrom: null,
      },
    ]
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'BL procesados' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Ver detalle' }))

    expect(await screen.findByText(/Falló el servicio de lectura/)).toBeTruthy()
    expect(screen.getByRole('heading', { name: 'BL sin número' })).toBeTruthy()
  })

  it('explica el límite de tamaño aunque el proxy responda sin cuerpo', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'BL procesados' }))
    await screen.findByText('Todavía no se procesó ningún BL.')

    uploadPdf()

    expect(await screen.findByText('El archivo supera el tamaño máximo de 20 MB.')).toBeTruthy()
  })

  async function openBl(bl: BlHistory) {
    backend.bls = [bl]
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'BL procesados' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Ver detalle' }))
    return screen.findByRole('region', { name: 'Detalle del BL' })
  }

  it('reprocesa un BL en error y muestra todos sus intentos', async () => {
    const detail = await openBl({
      blId: 'bl3',
      blNumber: 'ATL123',
      attempts: [
        attempt({ id: 'a3', status: 'ERROR', errorReason: 'CARRIER_NOT_FOUND' }),
      ],
      documentAvailable: true,
      documentRetentionDays: 7,
      source: 'UPLOAD',
      receivedFrom: null,
    })
    expect(within(detail).queryByRole('button', { name: /Aprobar manualmente/ })).toBeNull()

    fireEvent.click(await within(detail).findByRole('button', { name: /Reprocesar/ }))

    expect(await screen.findByText('Documento reprocesado.')).toBeTruthy()
    const attempts = within(detail).getByRole('list', { name: 'Intentos del BL' })
    const items = within(attempts).getAllByRole('listitem')
    expect(items).toHaveLength(2)
    expect(within(items[0]).getByText('Validado')).toBeTruthy()
    expect(within(items[0]).getByText(/admin@ejemplo.com · actual/)).toBeTruthy()
    expect(within(items[1]).getByText(/Ninguna naviera configurada/)).toBeTruthy()
    expect(within(detail).queryByRole('button', { name: /Reprocesar/ })).toBeNull()
  })

  it('aprueba manualmente un documento ilegible después de confirmar', async () => {
    const detail = await openBl({
      blId: 'bl4',
      blNumber: null,
      attempts: [
        attempt({ id: 'a4', status: 'ERROR', errorReason: 'DOCUMENT_UNREADABLE' }),
      ],
      documentAvailable: true,
      documentRetentionDays: 7,
      source: 'UPLOAD',
      receivedFrom: null,
    })

    fireEvent.click(await within(detail).findByRole('button', { name: /Aprobar manualmente/ }))
    const confirmation = within(detail).getByRole('group', {
      name: 'Confirmar aprobación manual',
    })
    expect(within(confirmation).getByText(/Confirmá solo si revisaste el PDF/)).toBeTruthy()
    fireEvent.click(within(confirmation).getByRole('button', { name: 'Cancelar' }))
    expect(within(detail).queryByRole('group')).toBeNull()

    fireEvent.click(within(detail).getByRole('button', { name: /Aprobar manualmente/ }))
    fireEvent.click(within(detail).getByRole('button', { name: 'Confirmar aprobación' }))

    expect(await screen.findByText('BL aprobado manualmente.')).toBeTruthy()
    expect(
      within(detail).getAllByText(/Aprobado manualmente por admin@ejemplo.com/).length,
    ).toBeGreaterThan(0)
    expect(within(detail).queryByRole('button', { name: /Aprobar manualmente/ })).toBeNull()
  })

  it('abre el PDF en una pestaña nueva con una descarga autenticada', async () => {
    const tab = { location: { href: '' }, close: vi.fn() }
    vi.spyOn(window, 'open').mockReturnValue(tab as unknown as Window)
    URL.createObjectURL = vi.fn(() => 'blob:pdf-de-prueba')
    URL.revokeObjectURL = vi.fn()
    const detail = await openBl({
      blId: 'bl5',
      blNumber: 'ATL123',
      attempts: [attempt({ id: 'a5' })],
      documentAvailable: true,
      documentRetentionDays: 7,
      source: 'UPLOAD',
      receivedFrom: null,
    })

    fireEvent.click(within(detail).getByRole('button', { name: /Ver PDF/ }))

    await waitFor(() => expect(tab.location.href).toBe('blob:pdf-de-prueba'))
    expect(window.open).toHaveBeenCalledWith('', '_blank')
  })

  it('explica por qué no se puede ver ni reprocesar un PDF ya borrado', async () => {
    const detail = await openBl({
      blId: 'bl6',
      blNumber: 'ATL123',
      attempts: [
        attempt({ id: 'a6', status: 'ERROR', errorReason: 'READING_SERVICE_FAILED' }),
      ],
      documentAvailable: false,
      documentRetentionDays: 5,
      source: 'UPLOAD',
      receivedFrom: null,
    })

    expect(
      (within(detail).getByRole('button', { name: /Ver PDF/ }) as HTMLButtonElement).disabled,
    ).toBe(true)
    expect(
      (within(detail).getByRole('button', { name: /Reprocesar/ }) as HTMLButtonElement).disabled,
    ).toBe(true)
    // El plazo viene de la API, no de una constante del frontend.
    expect(within(detail).getByText(/se borra 5 días después de subirlo/)).toBeTruthy()
  })

  it('pagina el historial con Anterior y Siguiente', async () => {
    backend.bls = Array.from({ length: 25 }, (_, i) => ({
      blId: `bl-p${i}`,
      blNumber: `PAG${String(i).padStart(3, '0')}`,
      attempts: [attempt({ id: `ap${i}` })],
      documentAvailable: true,
      documentRetentionDays: 7,
      source: 'UPLOAD',
      receivedFrom: null,
    }))
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'BL procesados' }))
    const list = await screen.findByRole('region', { name: 'Lista de BL procesados' })
    expect(await within(list).findByText('PAG000')).toBeTruthy()
    expect(within(list).getByText('Página 1 de 2 · 25 BL')).toBeTruthy()
    const previous = within(list).getByRole('button', { name: 'Anterior' }) as HTMLButtonElement
    expect(previous.disabled).toBe(true)

    fireEvent.click(within(list).getByRole('button', { name: 'Siguiente' }))

    expect(await within(list).findByText('PAG020')).toBeTruthy()
    expect(within(list).queryByText('PAG000')).toBeNull()
    expect(within(list).getByText('Página 2 de 2 · 25 BL')).toBeTruthy()
    expect(
      (within(list).getByRole('button', { name: 'Siguiente' }) as HTMLButtonElement).disabled,
    ).toBe(true)
  })
})

describe('filtros del historial', () => {
  function bl(blId: string, blNumber: string, overrides: Partial<BlHistory> = {}): BlHistory {
    return {
      blId,
      blNumber,
      attempts: [attempt({ id: `a-${blId}` })],
      documentAvailable: true,
      documentRetentionDays: 7,
      source: 'UPLOAD',
      receivedFrom: null,
      ...overrides,
    }
  }

  async function openHistory() {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'BL procesados' }))
    return screen.findByRole('region', { name: 'Lista de BL procesados' })
  }

  it('filtra por estado, origen y número, y al limpiar vuelve a mostrar todo', async () => {
    backend.bls = [
      bl('b1', 'ATL111'),
      bl('b2', 'ATL222', {
        attempts: [attempt({ id: 'a-b2', status: 'REJECTED' })],
        source: 'EMAIL',
        receivedFrom: 'agencia@ejemplo.com',
      }),
      bl('b3', 'MSC333', { attempts: [attempt({ id: 'a-b3', status: 'REJECTED' })] }),
    ]
    const list = await openHistory()
    expect(await within(list).findByText('MSC333')).toBeTruthy()

    fireEvent.change(within(list).getByLabelText('Estado'), { target: { value: 'REJECTED' } })
    fireEvent.change(within(list).getByLabelText('Origen'), { target: { value: 'EMAIL' } })
    fireEvent.change(within(list).getByLabelText('Número de BL'), { target: { value: ' atl ' } })
    fireEvent.click(within(list).getByRole('button', { name: 'Filtrar' }))

    await waitFor(() => expect(within(list).queryByText('MSC333')).toBeNull())
    expect(within(list).getByText('ATL222')).toBeTruthy()
    expect(within(list).queryByText('ATL111')).toBeNull()
    expect(backend.lastHistoryQuery?.get('status')).toBe('REJECTED')
    expect(backend.lastHistoryQuery?.get('source')).toBe('EMAIL')
    expect(backend.lastHistoryQuery?.get('blNumber')).toBe('atl')

    fireEvent.change(within(list).getByLabelText('Número de BL'), { target: { value: 'zzz' } })
    fireEvent.click(within(list).getByRole('button', { name: 'Filtrar' }))
    expect(await within(list).findByText('Ningún BL coincide con los filtros.')).toBeTruthy()

    fireEvent.click(within(list).getByRole('button', { name: 'Limpiar' }))
    expect(await within(list).findByText('MSC333')).toBeTruthy()
    expect(within(list).getByText('ATL111')).toBeTruthy()
    expect((within(list).getByLabelText('Estado') as HTMLSelectElement).value).toBe('')
    expect(backend.lastHistoryQuery?.has('status')).toBe(false)
  })

  it('envía las fechas como medianoche local, con el día de "Hasta" incluido', async () => {
    backend.bls = [bl('b1', 'ATL111')]
    const list = await openHistory()
    await within(list).findByText('ATL111')

    fireEvent.change(within(list).getByLabelText('Desde'), { target: { value: '2026-12-01' } })
    fireEvent.change(within(list).getByLabelText('Hasta'), { target: { value: '2026-12-14' } })
    fireEvent.click(within(list).getByRole('button', { name: 'Filtrar' }))

    await waitFor(() => expect(backend.lastHistoryQuery?.has('from')).toBe(true))
    expect(backend.lastHistoryQuery?.get('from')).toBe(new Date(2026, 11, 1).toISOString())
    expect(backend.lastHistoryQuery?.get('to')).toBe(new Date(2026, 11, 15).toISOString())
  })

  it('conserva los filtros aplicados al cambiar de página', async () => {
    backend.bls = Array.from({ length: 25 }, (_, i) => bl(`b${i}`, `ATL${String(i).padStart(3, '0')}`))
    const list = await openHistory()
    await within(list).findByText('ATL000')

    fireEvent.change(within(list).getByLabelText('Número de BL'), { target: { value: 'ATL' } })
    fireEvent.click(within(list).getByRole('button', { name: 'Filtrar' }))
    await waitFor(() => expect(backend.lastHistoryQuery?.get('blNumber')).toBe('ATL'))
    // Un cambio sin aplicar no debe viajar al paginar.
    fireEvent.change(within(list).getByLabelText('Estado'), { target: { value: 'ERROR' } })
    fireEvent.click(within(list).getByRole('button', { name: 'Siguiente' }))

    expect(await within(list).findByText('ATL020')).toBeTruthy()
    expect(backend.lastHistoryQuery?.get('page')).toBe('1')
    expect(backend.lastHistoryQuery?.get('blNumber')).toBe('ATL')
    expect(backend.lastHistoryQuery?.has('status')).toBe(false)
  })
})

describe('casillas de correo', () => {
  function mailbox(overrides: Partial<Mailbox> = {}): Mailbox {
    return {
      id: 'm-bl',
      name: 'BL de importación',
      host: 'imap.ejemplo.com',
      port: 993,
      username: 'bl@ejemplo.com',
      folder: 'INBOX',
      connectedAt: '2026-12-03T10:00:00Z',
      lastCheckedAt: '2026-12-03T10:02:00Z',
      lastError: null,
      smtpHost: null,
      smtpPort: null,
      ...overrides,
    }
  }

  async function openMailboxes() {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'Casillas' }))
    return screen.findByRole('region', { name: 'Lista de casillas' })
  }

  it('un ADMIN agrega una casilla y la ve en la tabla', async () => {
    await openMailboxes()
    fireEvent.click(await screen.findByRole('button', { name: 'Nueva casilla' }))
    fireEvent.change(screen.getByLabelText('Nombre'), { target: { value: 'BL de importación' } })
    fireEvent.change(screen.getByLabelText('Servidor IMAP'), { target: { value: 'imap.ejemplo.com' } })
    fireEvent.change(screen.getByLabelText('Usuario'), { target: { value: 'bl@ejemplo.com' } })

    fireEvent.click(screen.getByRole('button', { name: 'Agregar casilla' }))
    expect(await screen.findByText('Ingresá la contraseña de la casilla.')).toBeTruthy()

    fireEvent.change(screen.getByLabelText('Contraseña'), { target: { value: 'clave-imap' } })
    fireEvent.click(screen.getByRole('button', { name: 'Agregar casilla' }))

    expect(await screen.findByText('Casilla agregada.')).toBeTruthy()
    const table = screen.getByRole('region', { name: 'Lista de casillas' })
    expect(within(table).getByText('imap.ejemplo.com:993 · INBOX')).toBeTruthy()
    expect(within(table).getByText('Sin revisar todavía')).toBeTruthy()
    expect(backend.mailboxes[0].port).toBe(993)
  })

  it('prueba la conexión y muestra el mensaje del backend', async () => {
    backend.mailboxes = [mailbox(), mailbox({ id: 'm-mal', name: 'Mal escrita', host: 'imap.mal.com' })]
    const table = await openMailboxes()

    const good = (await within(table).findByText('BL de importación')).closest('tr')!
    fireEvent.click(within(good).getByRole('button', { name: 'Probar conexión' }))
    expect(await within(good).findByText('Conexión exitosa')).toBeTruthy()

    const bad = within(table).getByText('Mal escrita').closest('tr')!
    fireEvent.click(within(bad).getByRole('button', { name: 'Probar conexión' }))
    expect(
      await within(bad).findByText('No se pudo conectar al servidor: revisá el host y el puerto'),
    ).toBeTruthy()
  })

  it('al editar sin escribir la contraseña no la envía', async () => {
    backend.mailboxes = [mailbox()]
    const table = await openMailboxes()
    const row = (await within(table).findByText('BL de importación')).closest('tr')!
    fireEvent.click(within(row).getByRole('button', { name: 'Editar' }))
    expect(
      screen.getByPlaceholderText('Dejala vacía para conservar la actual'),
    ).toBeTruthy()
    fireEvent.change(screen.getByLabelText('Nombre'), { target: { value: 'BL renombrada' } })

    fireEvent.click(screen.getByRole('button', { name: 'Guardar cambios' }))

    expect(await screen.findByText('Casilla actualizada.')).toBeTruthy()
    expect(backend.lastMailboxUpdate).toMatchObject({ name: 'BL renombrada' })
    expect(backend.lastMailboxUpdate).not.toHaveProperty('password')
  })

  it('muestra el error del último sondeo y elimina una casilla después de confirmar', async () => {
    backend.mailboxes = [mailbox({ lastError: 'El servidor rechazó el usuario o la contraseña' })]
    const table = await openMailboxes()
    expect(
      await within(table).findByText('El servidor rechazó el usuario o la contraseña'),
    ).toBeTruthy()

    fireEvent.click(within(table).getByRole('button', { name: 'Eliminar' }))
    const confirm = within(table).getByRole('group', {
      name: 'Confirmar eliminación de BL de importación',
    })
    expect(backend.mailboxes).toHaveLength(1)
    fireEvent.click(within(confirm).getByRole('button', { name: 'Confirmar' }))

    expect(await screen.findByText('Casilla eliminada.')).toBeTruthy()
    expect(within(table).getByText('Todavía no hay casillas.')).toBeTruthy()
  })

  it('un USER no ve las casillas', async () => {
    sessionStorage.setItem('blvalidator.token', 'token-u-user')
    backend.sessions = { 'token-u-user': operator }
    await renderLoaded()

    expect(screen.queryByRole('button', { name: 'Casillas' })).toBeNull()
  })

  it('el historial indica qué BL llegaron por correo y de quién', async () => {
    backend.bls = [
      {
        blId: 'bl-correo',
        blNumber: 'ATL555',
        attempts: [
          attempt({ status: 'ERROR', errorReason: 'CARRIER_NOT_FOUND', createdByEmail: null }),
        ],
        documentAvailable: true,
        documentRetentionDays: 7,
        source: 'EMAIL',
        receivedFrom: 'agencia@ejemplo.com',
      },
    ]
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'BL procesados' }))

    const list = await screen.findByRole('region', { name: 'Lista de BL procesados' })
    expect(await within(list).findByRole('img', { name: 'Recibido por correo' })).toBeTruthy()
    fireEvent.click(within(list).getByRole('button', { name: 'Ver detalle' }))
    const detail = await screen.findByRole('region', { name: 'Detalle del BL' })
    expect(
      await within(detail).findByText(/recibido por correo de agencia@ejemplo\.com/),
    ).toBeTruthy()
    // Naviera no encontrada es un error de configuración: no se le avisa al remitente.
    expect(within(detail).queryByRole('button', { name: 'Avisar al remitente' })).toBeNull()
  })

  it('configura el SMTP de una casilla y al borrarlo la deja solo de lectura', async () => {
    backend.mailboxes = [mailbox()]
    const table = await openMailboxes()
    const row = (await within(table).findByText('BL de importación')).closest('tr')!
    expect(within(row).getByText('Sin SMTP: no envía avisos')).toBeTruthy()

    fireEvent.click(within(row).getByRole('button', { name: 'Editar' }))
    expect((screen.getByLabelText('Puerto SMTP') as HTMLInputElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText('Servidor SMTP (opcional)'), {
      target: { value: 'smtp.ejemplo.com' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Guardar cambios' }))

    expect(await within(table).findByText('Avisos por smtp.ejemplo.com:465')).toBeTruthy()
    expect(backend.lastMailboxUpdate).toMatchObject({ smtpHost: 'smtp.ejemplo.com', smtpPort: 465 })

    fireEvent.click(within(row).getByRole('button', { name: 'Editar' }))
    expect((screen.getByLabelText('Servidor SMTP (opcional)') as HTMLInputElement).value).toBe(
      'smtp.ejemplo.com',
    )
    fireEvent.change(screen.getByLabelText('Servidor SMTP (opcional)'), { target: { value: ' ' } })
    fireEvent.click(screen.getByRole('button', { name: 'Guardar cambios' }))

    expect(await within(table).findByText('Sin SMTP: no envía avisos')).toBeTruthy()
    expect(backend.lastMailboxUpdate).not.toHaveProperty('smtpHost')
  })
})

describe('avisos al remitente', () => {
  function emailedBl(overrides: Partial<Attempt> = {}): BlHistory {
    return {
      blId: 'bl-aviso',
      blNumber: 'ATL777',
      attempts: [
        attempt({
          id: 'a-rechazo',
          status: 'REJECTED',
          createdByEmail: null,
          fields: [
            {
              section: 'CONSIGNEE',
              name: 'CUIT',
              expectedValue: '30-2',
              foundValue: '30-1',
              result: 'MISMATCH',
            },
          ],
          ...overrides,
        }),
      ],
      documentAvailable: true,
      documentRetentionDays: 7,
      source: 'EMAIL',
      receivedFrom: 'agencia@ejemplo.com',
    }
  }

  async function openDetail() {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'BL procesados' }))
    const list = await screen.findByRole('region', { name: 'Lista de BL procesados' })
    fireEvent.click(await within(list).findByRole('button', { name: 'Ver detalle' }))
    return screen.findByRole('region', { name: 'Aviso al remitente' })
  }

  it('muestra el correo antes de enviarlo y después su estado', async () => {
    backend.bls = [emailedBl()]
    const panel = await openDetail()

    fireEvent.click(await within(panel).findByRole('button', { name: 'Avisar al remitente' }))
    const preview = await within(panel).findByRole('group', { name: 'Vista previa del aviso' })
    expect(within(preview).getByText('agencia@ejemplo.com')).toBeTruthy()
    expect(within(preview).getByText('Re: BL para revisar')).toBeTruthy()
    expect(within(preview).getByText(/Revisamos el BL y encontramos diferencias/)).toBeTruthy()
    // Mirar la vista previa no envía nada.
    expect(backend.senderNotices['bl-aviso'] ?? []).toHaveLength(0)

    fireEvent.click(within(preview).getByRole('button', { name: 'Enviar aviso' }))
    expect(await within(panel).findByText(/pendiente de envío/)).toBeTruthy()
    expect(backend.senderNotices['bl-aviso']).toHaveLength(1)

    // El backend lo envía en segundo plano; la persona actualiza el estado.
    Object.assign(backend.senderNotices['bl-aviso'][0], {
      status: 'SENT',
      sendAttempts: 1,
      sentAt: '2026-12-04T10:01:00Z',
    })
    fireEvent.click(within(panel).getByRole('button', { name: 'Actualizar estado' }))
    expect(await within(panel).findByText(/Aviso enviado a agencia@ejemplo\.com/)).toBeTruthy()
  })

  it('explica por qué no se puede avisar y permite cancelar la vista previa', async () => {
    backend.bls = [emailedBl()]
    backend.noticeError = 'Configurá el SMTP de la casilla "BL" para poder avisar al remitente'
    const panel = await openDetail()

    fireEvent.click(await within(panel).findByRole('button', { name: 'Avisar al remitente' }))
    expect(await within(panel).findByRole('alert')).toBeTruthy()
    expect(within(panel).getByText(backend.noticeError)).toBeTruthy()

    backend.noticeError = undefined
    fireEvent.click(within(panel).getByRole('button', { name: 'Avisar al remitente' }))
    const preview = await within(panel).findByRole('group', { name: 'Vista previa del aviso' })
    fireEvent.click(within(preview).getByRole('button', { name: 'Cancelar' }))
    expect(within(panel).queryByRole('group', { name: 'Vista previa del aviso' })).toBeNull()
    expect(within(panel).queryByRole('alert')).toBeNull()
  })

  it('muestra un envío fallido con su motivo y permite volver a intentarlo', async () => {
    backend.bls = [emailedBl({ status: 'ERROR', errorReason: 'DOCUMENT_UNREADABLE', fields: [] })]
    backend.senderNotices['bl-aviso'] = [
      {
        id: 'n-viejo',
        attemptId: 'a-rechazo',
        kind: 'UNREADABLE',
        status: 'FAILED',
        recipient: 'agencia@ejemplo.com',
        subject: 'Re: BL para revisar',
        requestedAt: '2026-12-04T09:00:00Z',
        sendAttempts: 3,
        nextAttemptAt: null,
        sentAt: null,
        lastError: 'El servidor SMTP rechazó el usuario o la contraseña',
      },
    ]
    const panel = await openDetail()

    expect(
      await within(panel).findByText(/El servidor SMTP rechazó el usuario o la contraseña/),
    ).toBeTruthy()
    fireEvent.click(within(panel).getByRole('button', { name: 'Volver a intentar' }))

    expect(await within(panel).findByText(/pendiente de envío/)).toBeTruthy()
    expect(backend.senderNotices['bl-aviso'][0].status).toBe('PENDING')
  })

  it('un BL subido a mano no ofrece avisar al remitente', async () => {
    backend.bls = [{ ...emailedBl(), source: 'UPLOAD', receivedFrom: null }]
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'BL procesados' }))
    const list = await screen.findByRole('region', { name: 'Lista de BL procesados' })
    fireEvent.click(await within(list).findByRole('button', { name: 'Ver detalle' }))
    const detail = await screen.findByRole('region', { name: 'Detalle del BL' })

    expect(await within(detail).findByText('No coincide')).toBeTruthy()
    expect(within(detail).queryByRole('region', { name: 'Aviso al remitente' })).toBeNull()
  })
})

describe('auditoría', () => {
  function event(overrides: Partial<AuditEvent> = {}): AuditEvent {
    return {
      id: `e${++nextId}`,
      occurredAt: '2026-12-04T10:00:00Z',
      area: 'CONFIGURATION',
      action: 'TEMPLATE_FIELD_UPDATED',
      targetType: 'TEMPLATE_FIELD',
      targetId: 'f1',
      actorEmail: admin.email,
      summary: 'Plantilla "General": CONSIGNEE › "CUIT" = "30-1" → CONSIGNEE › "CUIT" = "30-2"',
      ...overrides,
    }
  }

  async function openAudit() {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'Auditoría' }))
    return screen.findByRole('region', { name: 'Registro de auditoría' })
  }

  it('un ADMIN ve quién hizo qué y filtra por área', async () => {
    backend.auditEvents = [
      event(),
      event({
        area: 'BL',
        action: 'BL_RECEIVED_BY_EMAIL',
        actorEmail: null,
        summary: 'BL ATL1 recibido por correo de agencia@ejemplo.com: REJECTED',
      }),
    ]
    const region = await openAudit()

    expect(await within(region).findByText('Campo editado')).toBeTruthy()
    expect(within(region).getByText(/"30-1" → CONSIGNEE/)).toBeTruthy()
    expect(within(region).getByText('admin@ejemplo.com')).toBeTruthy()
    // Las acciones automáticas no tienen una persona como autor.
    expect(within(region).getByText('Sistema')).toBeTruthy()

    fireEvent.change(within(region).getByLabelText('Área'), { target: { value: 'BL' } })

    expect(await within(region).findByText('BL recibido por correo')).toBeTruthy()
    await waitFor(() => expect(within(region).queryByText('Campo editado')).toBeNull())
    expect(vi.mocked(fetch).mock.calls.some(([url]) => String(url).includes('area=BL'))).toBe(true)
  })

  it('pagina el registro y al cambiar el filtro vuelve a la primera página', async () => {
    backend.auditEvents = Array.from({ length: 51 }, (_, index) =>
      event({ summary: `Evento ${index + 1}` }),
    )
    const region = await openAudit()
    expect(await within(region).findByText('Página 1 de 2 · 51 eventos')).toBeTruthy()

    fireEvent.click(within(region).getByRole('button', { name: 'Siguiente' }))
    expect(await within(region).findByText('Evento 51')).toBeTruthy()

    fireEvent.change(within(region).getByLabelText('Área'), { target: { value: 'ACCOUNT' } })
    expect(await within(region).findByText('No hay eventos registrados.')).toBeTruthy()
    expect(String(vi.mocked(fetch).mock.calls.at(-1)![0])).toContain('page=0')
  })

  it('un USER no ve la auditoría', async () => {
    sessionStorage.setItem('blvalidator.token', 'token-u-user')
    backend.sessions = { 'token-u-user': operator }
    await renderLoaded()

    expect(screen.queryByRole('button', { name: 'Auditoría' })).toBeNull()
  })
})

describe('sesión y permisos', () => {
  function login(email: string, password: string) {
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: email } })
    fireEvent.change(screen.getByLabelText('Contraseña'), { target: { value: password } })
    fireEvent.click(screen.getByRole('button', { name: 'Ingresar' }))
  }

  it('sin sesión muestra el login y al ingresar abre la aplicación', async () => {
    sessionStorage.clear()
    render(<App />)

    login(admin.email, 'incorrecta')
    expect(await screen.findByText('El email o la contraseña son incorrectos')).toBeTruthy()

    login(admin.email, 'contraseña-correcta')
    expect(
      await screen.findByRole('heading', { name: 'Instrucción general' }),
    ).toBeTruthy()
    expect(sessionStorage.getItem('blvalidator.token')).toBe('token-u-admin')
  })

  it('registra una empresa nueva', async () => {
    sessionStorage.clear()
    render(<App />)
    fireEvent.click(screen.getByRole('button', { name: 'Crear una empresa' }))
    fireEvent.change(screen.getByLabelText('Nombre de la empresa'), {
      target: { value: 'Mi Importadora' },
    })
    fireEvent.change(screen.getByLabelText('Email'), {
      target: { value: 'nuevo@ejemplo.com' },
    })
    // La contraseña se elige con el enlace del correo, no en este formulario.
    expect(screen.queryByLabelText('Contraseña')).toBeNull()
    fireEvent.click(screen.getByRole('button', { name: 'Crear empresa' }))

    expect(
      await screen.findByText(/Te enviamos un correo a nuevo@ejemplo.com para confirmar el alta/),
    ).toBeTruthy()
    expect(backend.lastRegistration).toEqual({
      companyName: 'Mi Importadora',
      email: 'nuevo@ejemplo.com',
    })
    // Vuelve al login: todavía no hay sesión.
    expect(screen.getByRole('button', { name: 'Ingresar' })).toBeTruthy()
    expect(sessionStorage.getItem('blvalidator.token')).toBeNull()
  })

  it('vuelve al login si el servidor invalida la sesión', async () => {
    await renderLoaded()
    delete backend.sessions['token-u-admin']

    fireEvent.click(screen.getByRole('button', { name: 'BL procesados' }))

    expect(
      await screen.findByText('Tu sesión terminó. Iniciá sesión nuevamente.'),
    ).toBeTruthy()
    expect(sessionStorage.getItem('blvalidator.token')).toBeNull()
  })

  it('cerrar sesión borra el token y muestra el login', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'Cerrar sesión' }))
    expect(await screen.findByRole('button', { name: 'Ingresar' })).toBeTruthy()
    expect(sessionStorage.getItem('blvalidator.token')).toBeNull()
  })

  it('cierra la sesión en todos los dispositivos con el nombre accesible completo', async () => {
    await renderLoaded()
    // En pantallas angostas el botón dice "Salir de todos", pero se anuncia con el texto completo.
    fireEvent.click(
      screen.getByRole('button', { name: 'Cerrar sesión en todos los dispositivos' }),
    )
    expect(await screen.findByText('Cerraste la sesión en todos los dispositivos.')).toBeTruthy()
    expect(backend.sessions).toEqual({})
    expect(sessionStorage.getItem('blvalidator.token')).toBeNull()
  })

  it('un USER no ve la gestión de usuarios ni puede editar navieras', async () => {
    sessionStorage.setItem('blvalidator.token', 'token-u-user')
    backend.sessions = { 'token-u-user': operator }
    await renderLoaded()

    expect(screen.queryByRole('button', { name: 'Usuarios' })).toBeNull()
    fireEvent.click(screen.getByRole('button', { name: 'Navieras' }))
    expect(screen.queryByRole('button', { name: 'Nueva naviera' })).toBeNull()
    const row = screen.getByText('Naviera del Atlántico').closest('tr')!
    expect(within(row).queryByRole('button', { name: 'Editar' })).toBeNull()
    expect(
      screen.getByText('Solo un administrador puede crear o editar navieras.'),
    ).toBeTruthy()
  })

  it('un ADMIN invita a un usuario', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'Usuarios' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Invitar usuario' }))
    fireEvent.change(screen.getByLabelText('Email'), {
      target: { value: 'equipo@ejemplo.com' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Enviar invitación' }))

    expect(await screen.findByText('equipo@ejemplo.com')).toBeTruthy()
    expect(screen.getByText('Invitación pendiente')).toBeTruthy()
    // No puede deshabilitarse a sí mismo desde la interfaz.
    const table = screen.getByRole('region', { name: 'Lista de usuarios' })
    const ownRow = within(table).getByText(admin.email).closest('tr')!
    expect(within(ownRow).queryByRole('button', { name: 'Deshabilitar' })).toBeNull()
  })

  it('el enlace del correo permite elegir la contraseña', async () => {
    sessionStorage.clear()
    window.history.replaceState(null, '', '/?token=enlace-valido')
    render(<App />)

    fireEvent.change(screen.getByLabelText('Nueva contraseña'), {
      target: { value: 'mi-contraseña' },
    })
    fireEvent.change(screen.getByLabelText('Repetí la contraseña'), {
      target: { value: 'mi-contraseña' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Guardar contraseña' }))

    expect(
      await screen.findByText('Tu contraseña quedó guardada. Ya podés iniciar sesión.'),
    ).toBeTruthy()
    expect(window.location.search).toBe('')
  })

  it('la recuperación responde igual exista o no la cuenta', async () => {
    sessionStorage.clear()
    render(<App />)
    fireEvent.click(screen.getByRole('button', { name: 'Olvidé mi contraseña' }))
    fireEvent.change(screen.getByLabelText('Email'), {
      target: { value: 'quien-sea@ejemplo.com' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Enviar enlace' }))

    expect(await screen.findByText(/Si el email corresponde a una cuenta/)).toBeTruthy()
  })
})
