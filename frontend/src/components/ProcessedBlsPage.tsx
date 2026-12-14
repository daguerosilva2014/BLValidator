import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import {
  FileCheck2,
  FileText,
  FileUp,
  LoaderCircle,
  Mail,
  RotateCw,
  ShieldCheck,
} from 'lucide-react'
import { api, errorText } from '../api'
import { sectionLabels } from '../types'
import type {
  Attempt,
  BlHistory,
  PageResponse,
  BlSummary,
  ErrorReason,
  FieldResult,
  ValidationStatus,
} from '../types'
import { Feedback } from './Feedback'
import { canNotifySender, SenderNoticePanel } from './SenderNoticePanel'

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
    'Falló el servicio de lectura. El documento no tiene por qué estar mal: el sistema lo va a reintentar solo durante la próxima hora, o podés reprocesarlo.',
}

const dateFormat = new Intl.DateTimeFormat('es-AR', {
  dateStyle: 'short',
  timeStyle: 'short',
})

// Debe coincidir con blvalidator.documents.retention en el backend.
const DOCUMENT_RETENTION_DAYS = 7

function StatusBadge({ status }: { status: ValidationStatus }) {
  return (
    <span className={`bl-status bl-status-${status.toLowerCase()}`}>
      {statusLabels[status]}
    </span>
  )
}

// Un intento sin autor en un BL recibido por correo es el que creó la ingesta automática.
function attemptAuthor(attempt: Attempt, bl: BlHistory) {
  if (attempt.createdByEmail) return attempt.createdByEmail
  if (bl.source === 'EMAIL') {
    return bl.receivedFrom
      ? `recibido por correo de ${bl.receivedFrom}`
      : 'recibido por correo'
  }
  return 'usuario no registrado'
}

function AttemptSummary({ attempt, bl }: { attempt: Attempt; bl: BlHistory }) {
  if (attempt.approvedManually) {
    return (
      <>
        Aprobado manualmente por {attemptAuthor(attempt, bl)} el{' '}
        {dateFormat.format(new Date(attempt.createdAt))}
      </>
    )
  }
  return (
    <>
      {dateFormat.format(new Date(attempt.createdAt))} · {attemptAuthor(attempt, bl)}
    </>
  )
}

export function ProcessedBlsPage() {
  const [summaryPage, setSummaryPage] = useState<PageResponse<BlSummary> | null>(null)
  const [loading, setLoading] = useState(true)
  const [selected, setSelected] = useState<BlHistory | null>(null)
  const [file, setFile] = useState<File | null>(null)
  const [uploading, setUploading] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [reprocessing, setReprocessing] = useState(false)
  const [approving, setApproving] = useState(false)
  const [confirmingApproval, setConfirmingApproval] = useState(false)
  const [openingDocument, setOpeningDocument] = useState(false)
  const fileInput = useRef<HTMLInputElement>(null)

  // La página 0 tiene los BL más recientes: se vuelve a ella después de subir, reprocesar o aprobar.
  async function loadSummaries(page = 0) {
    try {
      setSummaryPage(await api.listProcessedBls(page))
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
    setConfirmingApproval(false)
    try {
      setSelected(await api.getProcessedBl(blId))
    } catch (exception) {
      setError(errorText(exception))
    }
  }

  async function reprocess(blId: string) {
    setReprocessing(true)
    setError('')
    setNotice('')
    setConfirmingApproval(false)
    try {
      setSelected(await api.reprocessBl(blId))
      setNotice('Documento reprocesado.')
      await loadSummaries()
    } catch (exception) {
      setError(errorText(exception))
    } finally {
      setReprocessing(false)
    }
  }

  async function approve(blId: string) {
    setApproving(true)
    setError('')
    setNotice('')
    try {
      setSelected(await api.approveBl(blId))
      setConfirmingApproval(false)
      setNotice('BL aprobado manualmente.')
      await loadSummaries()
    } catch (exception) {
      setError(errorText(exception))
    } finally {
      setApproving(false)
    }
  }

  async function openDocument(blId: string) {
    // La pestaña se abre antes del fetch: abrirla después de un await la bloquea el navegador.
    const tab = window.open('', '_blank')
    setOpeningDocument(true)
    setError('')
    try {
      const url = URL.createObjectURL(await api.downloadDocument(blId))
      if (tab) {
        tab.location.href = url
      } else {
        window.location.assign(url)
      }
      // La pestaña ya cargó el PDF; liberar la URL evita retener el archivo en memoria.
      setTimeout(() => URL.revokeObjectURL(url), 60_000)
    } catch (exception) {
      tab?.close()
      setError(errorText(exception))
    } finally {
      setOpeningDocument(false)
    }
  }

  const summaries = summaryPage?.items ?? []
  const currentPage = summaryPage?.page ?? 0
  const totalPages = summaryPage?.totalPages ?? 0

  // El último intento es el estado actual del BL; los anteriores se listan debajo.
  const latest = selected?.attempts.at(-1)
  const busy = reprocessing || approving
  const canReprocess = latest?.status === 'ERROR'
  const canApprove =
    latest?.status === 'ERROR' && latest.errorReason === 'DOCUMENT_UNREADABLE'

  return (
    <>
      <div className="page-header">
        <div>
          <h1>BL procesados</h1>
          <p>Subí un BL en PDF para compararlo con la plantilla de su naviera.</p>
        </div>
      </div>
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
            <span className="count-badge">{summaryPage?.totalItems ?? 0}</span>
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
                      <span className="bl-number">
                        <strong>{summary.blNumber ?? 'Sin número'}</strong>
                        {summary.source === 'EMAIL' && (
                          <Mail
                            size={14}
                            className="bl-source-icon"
                            role="img"
                            aria-label="Recibido por correo"
                          />
                        )}
                      </span>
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
          {totalPages > 1 && (
            <nav className="pagination" aria-label="Páginas del historial">
              <button
                type="button"
                className="button button-secondary button-small"
                disabled={currentPage === 0}
                onClick={() => loadSummaries(currentPage - 1)}
              >
                Anterior
              </button>
              <span className="pagination-status">
                Página {currentPage + 1} de {totalPages} · {summaryPage?.totalItems} BL
              </span>
              <button
                type="button"
                className="button button-secondary button-small"
                disabled={currentPage >= totalPages - 1}
                onClick={() => loadSummaries(currentPage + 1)}
              >
                Siguiente
              </button>
            </nav>
          )}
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
                      <AttemptSummary attempt={latest} bl={selected} />
                      {selected.attempts.length > 1 &&
                        ` · ${selected.attempts.length} intentos`}
                    </p>
                  </div>
                </div>
                <div className="detail-actions">
                  <button
                    type="button"
                    className="button button-secondary button-small"
                    disabled={!selected.documentAvailable || openingDocument}
                    onClick={() => openDocument(selected.blId)}
                  >
                    <FileText size={15} /> Ver PDF
                  </button>
                  {canReprocess && (
                    <button
                      type="button"
                      className="button button-secondary button-small"
                      disabled={!selected.documentAvailable || busy}
                      onClick={() => reprocess(selected.blId)}
                    >
                      {reprocessing ? (
                        <>
                          <LoaderCircle size={15} className="spin" /> Leyendo
                          documento…
                        </>
                      ) : (
                        <>
                          <RotateCw size={15} /> Reprocesar
                        </>
                      )}
                    </button>
                  )}
                  {canApprove && !confirmingApproval && (
                    <button
                      type="button"
                      className="button button-primary button-small"
                      disabled={busy}
                      onClick={() => setConfirmingApproval(true)}
                    >
                      <ShieldCheck size={15} /> Aprobar manualmente
                    </button>
                  )}
                </div>
                {!selected.documentAvailable && (
                  <p className="muted detail-note">
                    El PDF ya no está disponible: se borra {DOCUMENT_RETENTION_DAYS}{' '}
                    días después de subirlo. Para reprocesarlo, subilo de nuevo.
                  </p>
                )}
              </div>
              <div className="detail-body">
                {canApprove && confirmingApproval && (
                  <div
                    className="approval-confirm"
                    role="group"
                    aria-label="Confirmar aprobación manual"
                  >
                    <p>
                      Vas a marcar este BL como <strong>validado</strong> sin
                      comparación automática. Confirmá solo si revisaste el PDF.
                      Quedan registrados tu usuario y el momento de la aprobación.
                    </p>
                    <div className="approval-confirm-actions">
                      <button
                        type="button"
                        className="button button-primary button-small"
                        disabled={approving}
                        onClick={() => approve(selected.blId)}
                      >
                        {approving ? 'Aprobando…' : 'Confirmar aprobación'}
                      </button>
                      <button
                        type="button"
                        className="button button-quiet button-small"
                        disabled={approving}
                        onClick={() => setConfirmingApproval(false)}
                      >
                        Cancelar
                      </button>
                    </div>
                  </div>
                )}
                {latest.errorReason && (
                  <p className="error-message">
                    {errorReasonLabels[latest.errorReason]}
                  </p>
                )}
                {canNotifySender(selected, latest) && (
                  <SenderNoticePanel key={latest.id} bl={selected} latest={latest} />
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
                {selected.attempts.length > 1 && (
                  <div className="attempt-history">
                    <h3>Intentos</h3>
                    <ol aria-label="Intentos del BL">
                      {[...selected.attempts].reverse().map((attempt, index) => (
                        <li
                          key={attempt.id}
                          className={index === 0 ? 'attempt-current' : ''}
                        >
                          <StatusBadge status={attempt.status} />
                          <div>
                            <span className="attempt-meta">
                              <AttemptSummary attempt={attempt} bl={selected} />
                              {index === 0 && ' · actual'}
                            </span>
                            {attempt.errorReason && (
                              <small>{errorReasonLabels[attempt.errorReason]}</small>
                            )}
                            {attempt.fields.length > 0 && (
                              <small>
                                {attempt.fields.filter((f) => f.result === 'MATCH').length}{' '}
                                de {attempt.fields.length} campos coinciden
                              </small>
                            )}
                          </div>
                        </li>
                      ))}
                    </ol>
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
