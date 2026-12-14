import { clearToken, getToken } from './auth'
import type {
  Account,
  AuditArea,
  AuditEvent,
  AuthSession,
  BlHistory,
  BlSource,
  BlSummary,
  Carrier,
  ConnectionTestResult,
  Field,
  Mailbox,
  PageResponse,
  Role,
  Section,
  SenderNotice,
  SenderNoticePreview,
  Template,
  UserSummary,
  ValidationStatus,
} from './types'

const BASE_URL = '/api/v1'
export const HISTORY_PAGE_SIZE = 20
export const AUDIT_PAGE_SIZE = 50

export class ApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
  ) {
    super(message)
  }
}

export type FieldInput = {
  section: Section
  name: string
  expectedValue: string
}
// from es inclusivo y to exclusivo, como instantes ISO: el día lo define la zona del navegador, no el backend.
export type BlFilters = {
  status: ValidationStatus | null
  source: BlSource | null
  blNumber: string
  from: string | null
  to: string | null
}
export type CarrierInput = { name: string; prefix: string; templateId: string }
// Al editar, password se omite para conservar la guardada.
export type MailboxInput = {
  name: string
  host: string
  port: number
  username: string
  password?: string
  folder: string
  // Sin smtpHost la casilla solo lee; el backend usa 465 si falta el puerto.
  smtpHost?: string
  smtpPort?: number
}

let onUnauthorized: () => void = () => {}

/** App registra acá qué hacer cuando el backend rechaza la sesión (token vencido o invalidado). */
export function setUnauthorizedHandler(handler: () => void) {
  onUnauthorized = handler
}

// Toda llamada pasa por acá: agrega el token y muestra igual los errores del backend
// (RFC 9457 Problem Details: el texto para la persona viene en `detail`).
async function send(path: string, init: RequestInit = {}): Promise<Response> {
  const token = getToken()
  const headers = new Headers(init.headers)
  if (token) headers.set('Authorization', `Bearer ${token}`)
  let response: Response
  try {
    response = await fetch(BASE_URL + path, { ...init, headers })
  } catch {
    throw new ApiError(
      'No se pudo conectar con el servidor. Verificá que el backend esté en ejecución.',
      0,
    )
  }
  if (response.status === 401 && token) {
    clearToken()
    onUnauthorized()
  }
  if (!response.ok) {
    throw new ApiError(await errorMessage(response), response.status)
  }
  return response
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const response = await send(path, init)
  if (response.status === 204) {
    return undefined as T
  }
  return (await response.json()) as T
}

async function errorMessage(response: Response): Promise<string> {
  try {
    const body = await response.json()
    if (typeof body?.detail === 'string') return body.detail
  } catch {
    // El cuerpo no es JSON: por ejemplo, el proxy de Vite cuando el backend está apagado.
  }
  // Caddy corta los archivos de más de 21 MB antes de que lleguen al backend, y responde sin cuerpo.
  if (response.status === 413) {
    return 'El archivo supera el tamaño máximo de 20 MB.'
  }
  if (response.status >= 500) {
    return 'El servidor no responde. Verificá que el backend esté en ejecución.'
  }
  return 'No se pudo completar la operación. Intentá nuevamente.'
}

function sendJson<T>(method: string, path: string, body: unknown): Promise<T> {
  return request<T>(path, {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
}

export const api = {
  // 204 exista o no el email: el enlace para elegir la contraseña llega por correo.
  register: (companyName: string, email: string) =>
    sendJson<void>('POST', '/auth/register', { companyName, email }),
  login: (email: string, password: string) =>
    sendJson<AuthSession>('POST', '/auth/login', { email, password }),
  me: () => request<Account>('/auth/me'),
  logoutEverywhere: () =>
    request<void>('/auth/logout-all', { method: 'POST' }),
  requestPasswordReset: (email: string) =>
    sendJson<void>('POST', '/auth/password-recovery', { email }),
  resetPassword: (token: string, password: string) =>
    sendJson<void>('POST', '/auth/password-reset', { token, password }),

  listUsers: () => request<UserSummary[]>('/users'),
  inviteUser: (email: string, role: Role) =>
    sendJson<UserSummary>('POST', '/users', { email, role }),
  setUserEnabled: (id: string, enabled: boolean) =>
    sendJson<UserSummary>('PUT', `/users/${id}/status`, { enabled }),

  listTemplates: () => request<Template[]>('/templates'),
  createTemplate: (name: string) =>
    sendJson<Template>('POST', '/templates', { name }),
  addField: (templateId: string, input: FieldInput) =>
    sendJson<Field>('POST', `/templates/${templateId}/fields`, input),
  updateField: (templateId: string, fieldId: string, input: FieldInput) =>
    sendJson<Field>('PUT', `/templates/${templateId}/fields/${fieldId}`, input),
  deleteField: (templateId: string, fieldId: string) =>
    request<void>(`/templates/${templateId}/fields/${fieldId}`, {
      method: 'DELETE',
    }),

  listCarriers: () => request<Carrier[]>('/carriers'),
  createCarrier: (input: CarrierInput) =>
    sendJson<Carrier>('POST', '/carriers', input),
  updateCarrier: (id: string, input: CarrierInput) =>
    sendJson<Carrier>('PUT', `/carriers/${id}`, input),

  listMailboxes: () => request<Mailbox[]>('/mailboxes'),
  createMailbox: (input: MailboxInput) =>
    sendJson<Mailbox>('POST', '/mailboxes', input),
  updateMailbox: (id: string, input: MailboxInput) =>
    sendJson<Mailbox>('PUT', `/mailboxes/${id}`, input),
  deleteMailbox: (id: string) =>
    request<void>(`/mailboxes/${id}`, { method: 'DELETE' }),
  testMailboxConnection: (id: string) =>
    request<ConnectionTestResult>(`/mailboxes/${id}/connection-test`, {
      method: 'POST',
    }),

  listAuditEvents: (page: number, area: AuditArea | null) =>
    request<PageResponse<AuditEvent>>(
      `/audit-events?page=${page}&size=${AUDIT_PAGE_SIZE}${area ? `&area=${area}` : ''}`,
    ),

  listProcessedBls: (page: number, filters: BlFilters) => {
    const params = new URLSearchParams({ page: String(page), size: String(HISTORY_PAGE_SIZE) })
    if (filters.status) params.set('status', filters.status)
    if (filters.source) params.set('source', filters.source)
    if (filters.blNumber.trim()) params.set('blNumber', filters.blNumber.trim())
    if (filters.from) params.set('from', filters.from)
    if (filters.to) params.set('to', filters.to)
    return request<PageResponse<BlSummary>>(`/processed-bls?${params}`)
  },
  getProcessedBl: (id: string) => request<BlHistory>(`/processed-bls/${id}`),
  uploadBl: (file: File) => {
    const form = new FormData()
    form.append('file', file)
    // Sin Content-Type explícito: el navegador agrega el boundary del multipart.
    return request<BlHistory>('/processed-bls', { method: 'POST', body: form })
  },
  reprocessBl: (id: string) =>
    request<BlHistory>(`/processed-bls/${id}/reprocess`, { method: 'POST' }),
  approveBl: (id: string) =>
    request<BlHistory>(`/processed-bls/${id}/approve`, { method: 'POST' }),
  previewSenderNotice: (blId: string) =>
    request<SenderNoticePreview>(`/processed-bls/${blId}/sender-notice-preview`),
  // 202: el aviso queda pendiente y el backend lo envía en segundo plano.
  requestSenderNotice: (blId: string) =>
    request<SenderNotice>(`/processed-bls/${blId}/sender-notices`, { method: 'POST' }),
  listSenderNotices: (blId: string) =>
    request<SenderNotice[]>(`/processed-bls/${blId}/sender-notices`),
  // Con fetch y no con un enlace: un <a href> no puede enviar el header Authorization.
  downloadDocument: async (id: string) =>
    (await send(`/processed-bls/${id}/document`)).blob(),
}

export function errorText(error: unknown): string {
  return error instanceof ApiError
    ? error.message
    : 'Ocurrió un error inesperado.'
}
