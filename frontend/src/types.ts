// Los tipos de la API se generan desde openapi.json (npm run generate:api). Acá solo se les da el nombre que usa
// el frontend. Un campo puede ser null únicamente si el backend lo marca con @Nullable.
import type { components } from './api-schema'

type Schemas = components['schemas']

export type Field = Schemas['FieldResponse']
export type Template = Schemas['TemplateResponse']
export type Carrier = Schemas['CarrierResponse']
export type Mailbox = Schemas['MailboxResponse']
export type ConnectionTestResult = Schemas['ConnectionTestResult']
export type FieldEvaluation = Schemas['FieldEvaluation']
export type Attempt = Schemas['AttemptDetails']
export type BlHistory = Schemas['BlHistory']
export type BlSummary = Schemas['BlSummary']
export type SenderNoticePreview = Schemas['NoticePreview']
export type SenderNotice = Schemas['NoticeResponse']
export type AuditEvent = Schemas['AuditEventResponse']
export type Account = Schemas['AccountInfo']
export type AuthSession = Schemas['AuthSession']
export type UserSummary = Schemas['UserResponse']

// El backend genera un esquema por cada página (PageResponseBlSummary, PageResponseAuditEventResponse);
// los datos de paginación son los mismos en todas.
export type PageResponse<T> = Omit<Schemas['PageResponseBlSummary'], 'items'> & { items: T[] }

// Los enums llegan como uniones de texto dentro de cada esquema.
export type Section = Field['section']
export type BlSource = BlSummary['source']
export type ValidationStatus = BlSummary['status']
export type ErrorReason = NonNullable<BlSummary['errorReason']>
export type FieldResult = FieldEvaluation['result']
// CORRECTION: el BL tiene campos mal. UNREADABLE: no se pudo leer.
export type SenderNoticeKind = SenderNotice['kind']
export type SenderNoticeStatus = SenderNotice['status']
export type AuditArea = AuditEvent['area']
export type AuditActionCode = AuditEvent['action']
export type Role = Account['role']

export type View = 'processed' | 'templates' | 'carriers' | 'mailboxes' | 'users' | 'audit'

export const sectionLabels: Record<Section, string> = {
  CONSIGNEE: 'Consignee',
  DESCRIPTION_OF_GOODS: 'Description of goods',
}
