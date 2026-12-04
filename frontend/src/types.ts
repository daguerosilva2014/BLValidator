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
export type View = 'processed' | 'templates' | 'carriers' | 'mailboxes' | 'users'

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
  // false cuando el PDF ya se borró (se guarda 7 días).
  documentAvailable: boolean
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
