import type {
  BlHistory,
  BlSummary,
  Carrier,
  Field,
  Section,
  Template,
} from './types'

const BASE_URL = '/api/v1'

export class ApiError extends Error {}

export type FieldInput = {
  section: Section
  name: string
  expectedValue: string
}
export type CarrierInput = { name: string; prefix: string; templateId: string }

// Toda llamada pasa por acá: así los errores del backend ({ message }) se muestran igual en toda la interfaz.
async function request<T>(path: string, init?: RequestInit): Promise<T> {
  let response: Response
  try {
    response = await fetch(BASE_URL + path, init)
  } catch {
    throw new ApiError(
      'No se pudo conectar con el servidor. Verificá que el backend esté en ejecución.',
    )
  }
  if (!response.ok) {
    throw new ApiError(await errorMessage(response))
  }
  if (response.status === 204) {
    return undefined as T
  }
  return (await response.json()) as T
}

async function errorMessage(response: Response): Promise<string> {
  try {
    const body = await response.json()
    if (typeof body?.message === 'string') return body.message
  } catch {
    // El cuerpo no es JSON: por ejemplo, el proxy de Vite sin backend.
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

  listProcessedBls: () => request<BlSummary[]>('/processed-bls'),
  getProcessedBl: (id: string) => request<BlHistory>(`/processed-bls/${id}`),
  uploadBl: (file: File) => {
    const form = new FormData()
    form.append('file', file)
    // Sin Content-Type explícito: el navegador agrega el boundary del multipart.
    return request<BlHistory>('/processed-bls', { method: 'POST', body: form })
  },
}

export function errorText(error: unknown): string {
  return error instanceof ApiError
    ? error.message
    : 'Ocurrió un error inesperado.'
}
