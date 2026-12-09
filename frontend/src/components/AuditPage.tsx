import { useEffect, useState } from 'react'
import { api, errorText } from '../api'
import type { AuditActionCode, AuditArea, AuditEvent, PageResponse } from '../types'
import { Feedback } from './Feedback'

const areaLabels: Record<AuditArea, string> = {
  ACCOUNT: 'Cuentas',
  CONFIGURATION: 'Configuración',
  BL: 'BL',
}

const actionLabels: Record<AuditActionCode, string> = {
  COMPANY_REGISTERED: 'Empresa registrada',
  USER_INVITED: 'Usuario invitado',
  USER_ENABLED: 'Usuario habilitado',
  USER_DISABLED: 'Usuario deshabilitado',
  PASSWORD_CHANGED: 'Contraseña elegida',
  SESSIONS_REVOKED: 'Sesiones cerradas',
  TEMPLATE_CREATED: 'Plantilla creada',
  TEMPLATE_FIELD_ADDED: 'Campo agregado',
  TEMPLATE_FIELD_UPDATED: 'Campo editado',
  TEMPLATE_FIELD_DELETED: 'Campo borrado',
  CARRIER_CREATED: 'Naviera creada',
  CARRIER_UPDATED: 'Naviera editada',
  MAILBOX_CREATED: 'Casilla creada',
  MAILBOX_UPDATED: 'Casilla editada',
  MAILBOX_DELETED: 'Casilla borrada',
  BL_UPLOADED: 'BL subido',
  BL_RECEIVED_BY_EMAIL: 'BL recibido por correo',
  BL_REPROCESSED: 'BL reprocesado',
  BL_APPROVED_MANUALLY: 'BL aprobado manualmente',
  SENDER_NOTICE_REQUESTED: 'Aviso al remitente pedido',
  SENDER_NOTICE_FAILED: 'Aviso al remitente fallido',
}

const dateFormat = new Intl.DateTimeFormat('es-AR', {
  dateStyle: 'short',
  timeStyle: 'medium',
})

/** Registro de auditoría de la empresa: solo lectura y solo para ADMIN. */
export function AuditPage() {
  const [result, setResult] = useState<PageResponse<AuditEvent> | null>(null)
  const [area, setArea] = useState<AuditArea | null>(null)
  const [page, setPage] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  useEffect(() => {
    let active = true
    setLoading(true)
    api
      .listAuditEvents(page, area)
      .then((response) => {
        if (active) {
          setResult(response)
          setError('')
        }
      })
      .catch((exception) => {
        if (active) setError(errorText(exception))
      })
      .finally(() => {
        if (active) setLoading(false)
      })
    // Si cambia el filtro antes de que llegue la respuesta, la respuesta vieja se descarta.
    return () => {
      active = false
    }
  }, [page, area])

  function changeArea(value: string) {
    setArea(value === '' ? null : (value as AuditArea))
    setPage(0)
  }

  const events = result?.items ?? []
  const totalPages = result?.totalPages ?? 0

  return (
    <>
      <div className="page-header">
        <div>
          <h1>Auditoría</h1>
          <p>
            Quién cambió qué y cuándo. El registro no se puede editar ni borrar, y
            nunca incluye contraseñas.
          </p>
        </div>
      </div>
      <Feedback error={error} notice="" />
      <section className="panel" aria-label="Registro de auditoría">
        <div className="panel-header audit-header">
          <div>
            <h2>Eventos</h2>
            <p>Del más reciente al más antiguo.</p>
          </div>
          <div className="audit-filter">
            <label htmlFor="audit-area">Área</label>
            <select
              id="audit-area"
              value={area ?? ''}
              onChange={(event) => changeArea(event.target.value)}
            >
              <option value="">Todas</option>
              {(Object.keys(areaLabels) as AuditArea[]).map((key) => (
                <option key={key} value={key}>
                  {areaLabels[key]}
                </option>
              ))}
            </select>
          </div>
        </div>
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Fecha</th>
                <th>Quién</th>
                <th>Acción</th>
                <th>Detalle</th>
              </tr>
            </thead>
            <tbody>
              {loading && events.length === 0 && (
                <tr>
                  <td colSpan={4} className="muted">
                    Cargando eventos…
                  </td>
                </tr>
              )}
              {!loading && events.length === 0 && (
                <tr>
                  <td colSpan={4} className="muted">
                    No hay eventos registrados.
                  </td>
                </tr>
              )}
              {events.map((event) => (
                <tr key={event.id}>
                  <td className="audit-date">{dateFormat.format(new Date(event.occurredAt))}</td>
                  <td>{event.actorEmail ?? <span className="muted">Sistema</span>}</td>
                  <td>
                    <strong>{actionLabels[event.action] ?? event.action}</strong>
                    <small className="field-section">{areaLabels[event.area]}</small>
                  </td>
                  <td className="audit-summary">{event.summary}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        {totalPages > 1 && (
          <nav className="pagination" aria-label="Páginas de la auditoría">
            <button
              type="button"
              className="button button-secondary button-small"
              disabled={page === 0 || loading}
              onClick={() => setPage(page - 1)}
            >
              Anterior
            </button>
            <span className="pagination-status">
              Página {page + 1} de {totalPages} · {result?.totalItems} eventos
            </span>
            <button
              type="button"
              className="button button-secondary button-small"
              disabled={page >= totalPages - 1 || loading}
              onClick={() => setPage(page + 1)}
            >
              Siguiente
            </button>
          </nav>
        )}
      </section>
    </>
  )
}
