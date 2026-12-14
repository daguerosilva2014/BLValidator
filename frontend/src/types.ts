export type Section = 'CONSIGNEE' | 'DESCRIPTION_OF_GOODS'
export type Field = {
  id: string
  section: Section
  name: string
  // null: el campo no tiene valor esperado y no se evalúa.
  expectedValue: string | null
}
export type Template = { id: string; name: string; fields: Field[] }
export type Carrier = {
  id: string
  name: string
  prefix: string
  templateId: string
}
export type View = 'processed' | 'templates' | 'carriers' | 'mailboxes' | 'users' | 'audit'

export type Mailbox = {
  id: string
  name: string
  host: string
  port: number
  username: string
  folder: string
  connectedAt: string
  // null mientras el sondeo automático no la revisó.
  lastCheckedAt: string | null
  // null si la última revisión salió bien.
  lastError: string | null
  // null si la casilla solo lee: sin SMTP no puede avisar al remitente.
  smtpHost: string | null
  smtpPort: number | null
}
export type ConnectionTestResult = { success: boolean; message: string }
export type BlSource = 'UPLOAD' | 'EMAIL'

export type ValidationStatus = 'VALIDATED' | 'REJECTED' | 'ERROR'
export type ErrorReason =
  | 'CARRIER_NOT_FOUND'
  | 'NO_EVALUABLE_FIELDS'
  | 'BL_NUMBER_NOT_FOUND'
  | 'DOCUMENT_UNREADABLE'
  | 'READING_SERVICE_FAILED'
export type FieldResult = 'MATCH' | 'MISMATCH' | 'MISSING'

export type FieldEvaluation = {
  section: Section
  name: string
  expectedValue: string
  foundValue: string | null
  result: FieldResult
}
export type Attempt = {
  id: string
  createdAt: string
  status: ValidationStatus
  errorReason: ErrorReason | null
  fields: FieldEvaluation[]
  // null en los intentos anteriores al registro de autores.
  createdByEmail: string | null
  approvedManually: boolean
}
export type BlHistory = {
  blId: string
  blNumber: string | null
  attempts: Attempt[]
  // false cuando el PDF ya se borró por retención o nunca se guardó.
  documentAvailable: boolean
  // Cuántos días se guarda el PDF, según la configuración del backend.
  documentRetentionDays: number
  source: BlSource
  // Remitente del correo, si llegó por una casilla.
  receivedFrom: string | null
}
export type PageResponse<T> = {
  items: T[]
  page: number
  size: number
  totalItems: number
  totalPages: number
}
export type BlSummary = {
  blId: string
  blNumber: string | null
  processedAt: string
  status: ValidationStatus
  errorReason: ErrorReason | null
  source: BlSource
}

// CORRECTION: el BL tiene campos mal. UNREADABLE: no se pudo leer.
export type SenderNoticeKind = 'CORRECTION' | 'UNREADABLE'
export type SenderNoticeStatus = 'PENDING' | 'SENT' | 'FAILED'
export type SenderNoticePreview = {
  kind: SenderNoticeKind
  recipient: string
  subject: string
  body: string
}
export type SenderNotice = {
  id: string
  // Intento de validación al que corresponde: hay como máximo un aviso por intento.
  attemptId: string
  kind: SenderNoticeKind
  status: SenderNoticeStatus
  recipient: string
  subject: string
  requestedAt: string
  sendAttempts: number
  // null si ya no hay reintentos programados.
  nextAttemptAt: string | null
  sentAt: string | null
  lastError: string | null
}

export type AuditArea = 'ACCOUNT' | 'CONFIGURATION' | 'BL'
export type AuditActionCode =
  | 'COMPANY_REGISTERED'
  | 'USER_INVITED'
  | 'USER_ENABLED'
  | 'USER_DISABLED'
  | 'PASSWORD_CHANGED'
  | 'SESSIONS_REVOKED'
  | 'TEMPLATE_CREATED'
  | 'TEMPLATE_FIELD_ADDED'
  | 'TEMPLATE_FIELD_UPDATED'
  | 'TEMPLATE_FIELD_DELETED'
  | 'CARRIER_CREATED'
  | 'CARRIER_UPDATED'
  | 'MAILBOX_CREATED'
  | 'MAILBOX_UPDATED'
  | 'MAILBOX_DELETED'
  | 'BL_UPLOADED'
  | 'BL_RECEIVED_BY_EMAIL'
  | 'BL_REPROCESSED'
  | 'BL_APPROVED_MANUALLY'
  | 'SENDER_NOTICE_REQUESTED'
  | 'SENDER_NOTICE_FAILED'
export type AuditEvent = {
  id: string
  occurredAt: string
  area: AuditArea
  action: AuditActionCode
  targetType: string
  targetId: string | null
  // null si lo hizo el sistema (ingesta por correo, envío de avisos).
  actorEmail: string | null
  summary: string
}

export type Role = 'ADMIN' | 'USER'
export type Account = {
  userId: string
  email: string
  role: Role
  clientId: string
  clientName: string
}
export type AuthSession = { token: string; account: Account }
export type UserSummary = {
  id: string
  email: string
  role: Role
  enabled: boolean
  // Todavía no eligió su contraseña desde la invitación.
  pending: boolean
}

export const sectionLabels: Record<Section, string> = {
  CONSIGNEE: 'Consignee',
  DESCRIPTION_OF_GOODS: 'Description of goods',
}
