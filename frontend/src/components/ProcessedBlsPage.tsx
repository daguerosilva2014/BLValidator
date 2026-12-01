import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { FileCheck2, FileUp, LoaderCircle } from 'lucide-react'
import { api, errorText } from '../api'
import { sectionLabels } from '../types'
import type {
  BlHistory,
  BlSummary,
  ErrorReason,
  FieldResult,
  ValidationStatus,
} from '../types'
import { DemoBanner, Feedback } from './Feedback'

const statusLabels: Record<ValidationStatus, string> = {
  VALIDATED: 'Validado',
  REJECTED: 'Rechazado',
  ERROR: 'Error',
}

const resultLabels: Record<FieldResult, string> = {
  MATCH: 'Coincide',
  MISMATCH: 'No coincide',
  MISSING: 'Falta',
}

export const errorReasonLabels: Record<ErrorReason, string> = {
  CARRIER_NOT_FOUND:
    'Ninguna naviera configurada coincide con el prefijo del número de BL.',
  NO_EVALUABLE_FIELDS:
    'La plantilla de la naviera no tiene campos con valor esperado.',
  BL_NUMBER_NOT_FOUND: 'No se encontró el número de BL en el documento.',
  DOCUMENT_UNREADABLE:
    'El documento no se pudo leer con seguridad. Revisalo manualmente.',
  READING_SERVICE_FAILED:
    'Falló el servicio de lectura. El documento no tiene por qué estar mal: podés volver a subirlo.',
}

const dateFormat = new Intl.DateTimeFormat('es-AR', {
  dateStyle: 'short',
  timeStyle: 'short',
})

function StatusBadge({ status }: { status: ValidationStatus }) {
  return (
    <span className={`bl-status bl-status-${status.toLowerCase()}`}>
      {statusLabels[status]}
    </span>
  )
}

export function ProcessedBlsPage() {
  const [summaries, setSummaries] = useState<BlSummary[]>([])
  const [loading, setLoading] = useState(true)
  const [selected, setSelected] = useState<BlHistory | null>(null)
  const [file, setFile] = useState<File | null>(null)
  const [uploading, setUploading] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const fileInput = useRef<HTMLInputElement>(null)

  async function loadSummaries() {
    try {
      setSummaries(await api.listProcessedBls())
    } catch (exception) {
      setError(errorText(exception))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    void loadSummaries()
  }, [])

  async function upload(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!file) {
      setError('Elegí un archivo PDF.')
      return
    }
    setUploading(true)
    setError('')
    setNotice('')
    try {
      setSelected(await api.uploadBl(file))
      setNotice('Documento procesado.')
      setFile(null)
      if (fileInput.current) fileInput.current.value = ''
      await loadSummaries()
    } catch (exception) {
      setError(errorText(exception))
    } finally {
      setUploading(false)
    }
  }

  async function openDetail(blId: string) {
    setError('')
    setNotice('')
    try {
      setSelected(await api.getProcessedBl(blId))
    } catch (exception) {
      setError(errorText(exception))
    }
  }

  // Se muestra el último intento; los anteriores quedan en el historial del backend.
  const latest = selected?.attempts.at(-1)

  return (
    <>
      <div className="page-header">
        <div>
          <h1>BL procesados</h1>
          <p>Subí un BL en PDF para compararlo con la plantilla de su naviera.</p>
        </div>
      </div>
      <DemoBanner />
      <Feedback error={error} notice={notice} />

      <form className="panel upload-panel" onSubmit={upload}>
        <span className="detail-icon">
          <FileUp size={20} />
        </span>
        <div className="upload-copy">
          <label htmlFor="bl-file">Documento PDF</label>
          <input
            id="bl-file"
            ref={fileInput}
            type="file"
            accept="application/pdf,.pdf"
            disabled={uploading}
            onChange={(event) => setFile(event.target.files?.[0] ?? null)}
          />
          <small>
            Usá documentos ficticios o anonimizados: el PDF se envía al
            servicio de lectura con IA.
          </small>
        </div>
        <button
          type="submit"
          className="button button-primary"
          disabled={uploading || !file}
        >
          {uploading ? (
            <>
              <LoaderCircle size={17} className="spin" /> Leyendo documento…
            </>
          ) : (
            'Validar BL'
          )}
        </button>
      </form>
      {uploading && (
        <p className="muted upload-wait" aria-live="polite">
          La lectura con IA puede tardar hasta un minuto.
        </p>
      )}

      <div className="processed-layout">
        <section className="panel" aria-label="Lista de BL procesados">
          <div className="panel-header">
            <div>
              <h2>Historial</h2>
              <p>Último resultado de cada BL.</p>
            </div>
            <span className="count-badge">{summaries.length}</span>
          </div>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Número de BL</th>
                  <th>Estado</th>
                  <th>Procesado</th>
                  <th>
                    <span className="sr-only">Acciones</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {!loading && summaries.length === 0 && (
                  <tr>
                    <td colSpan={4} className="muted">
                      Todavía no se procesó ningún BL.
                    </td>
                  </tr>
                )}
                {summaries.map((summary) => (
                  <tr
                    key={summary.blId}
                    className={
                      summary.blId === selected?.blId ? 'row-selected' : ''
                    }
                  >
                    <td>
                      <strong>{summary.blNumber ?? 'Sin número'}</strong>
                    </td>
                    <td>
                      <StatusBadge status={summary.status} />
                    </td>
                    <td>{dateFormat.format(new Date(summary.processedAt))}</td>
                    <td>
                      <button
                        className="table-link"
                        onClick={() => openDetail(summary.blId)}
                      >
                        Ver detalle
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>

        <section className="panel" aria-label="Detalle del BL">
          {selected && latest ? (
            <>
              <div className="detail-header">
                <div className="detail-heading">
                  <span className="detail-icon">
                    <FileCheck2 size={20} />
                  </span>
                  <div>
                    <div className="detail-title-row">
                      <h2>{selected.blNumber ?? 'BL sin número'}</h2>
                      <StatusBadge status={latest.status} />
                    </div>
                    <p>
                      Procesado el {dateFormat.format(new Date(latest.createdAt))}
                      {selected.attempts.length > 1 &&
                        ` · ${selected.attempts.length} intentos`}
                    </p>
                  </div>
                </div>
              </div>
              <div className="detail-body">
                {latest.errorReason && (
                  <p className="error-message">
                    {errorReasonLabels[latest.errorReason]}
                  </p>
                )}
                {latest.fields.length > 0 && (
                  <div className="table-wrap">
                    <table>
                      <thead>
                        <tr>
                          <th>Campo</th>
                          <th>Esperado</th>
                          <th>Encontrado</th>
                          <th>Resultado</th>
                        </tr>
                      </thead>
                      <tbody>
                        {latest.fields.map((field) => (
                          <tr key={`${field.section}-${field.name}`}>
                            <td>
                              <strong>{field.name}</strong>
                              <small className="field-section">
                                {sectionLabels[field.section]}
                              </small>
                            </td>
                            <td>{field.expectedValue}</td>
                            <td>
                              {field.foundValue ?? (
                                <span className="muted">No encontrado</span>
                              )}
                            </td>
                            <td>
                              <span
                                className={`field-result field-result-${field.result.toLowerCase()}`}
                              >
                                {resultLabels[field.result]}
                              </span>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            </>
          ) : (
            <div className="detail-empty">
              <FileCheck2 size={24} />
              <h2>Elegí un BL</h2>
              <p>Subí un documento o abrí uno del historial.</p>
            </div>
          )}
        </section>
      </div>
    </>
  )
}
