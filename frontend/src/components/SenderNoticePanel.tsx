import { useEffect, useState } from 'react'
import { LoaderCircle, Send } from 'lucide-react'
import { api, errorText } from '../api'
import type {
  Attempt,
  BlHistory,
  ErrorReason,
  SenderNotice,
  SenderNoticePreview,
} from '../types'

// Errores que son del documento: los técnicos (naviera, plantilla, IA) no se le avisan al remitente.
const DOCUMENT_ERRORS: ErrorReason[] = ['DOCUMENT_UNREADABLE', 'BL_NUMBER_NOT_FOUND']

const dateFormat = new Intl.DateTimeFormat('es-AR', {
  dateStyle: 'short',
  timeStyle: 'short',
})

/** Solo decide si mostrar el botón: el backend vuelve a validar y explica si no se puede (por ejemplo, sin SMTP). */
export function canNotifySender(bl: BlHistory, latest: Attempt) {
  if (bl.source !== 'EMAIL') return false
  if (latest.status === 'REJECTED') return true
  return latest.status === 'ERROR' && latest.errorReason !== null
    && DOCUMENT_ERRORS.includes(latest.errorReason)
}

type Props = { bl: BlHistory; latest: Attempt }

/**
 * Aviso al remitente del último resultado. El padre la monta con key={latest.id}: al cambiar de BL o de intento,
 * el estado empieza de cero.
 */
export function SenderNoticePanel({ bl, latest }: Props) {
  const [notice, setNotice] = useState<SenderNotice | null>(null)
  const [preview, setPreview] = useState<SenderNoticePreview | null>(null)
  const [busy, setBusy] = useState<'preview' | 'send' | 'refresh' | null>(null)
  const [error, setError] = useState('')

  useEffect(() => {
    let active = true
    api
      .listSenderNotices(bl.blId)
      .then((notices) => {
        if (active) setNotice(notices.find((n) => n.attemptId === latest.id) ?? null)
      })
      .catch((exception) => {
        if (active) setError(errorText(exception))
      })
    // Si el usuario cambia de BL antes de que llegue la respuesta, no se pisa el estado del nuevo.
    return () => {
      active = false
    }
  }, [bl.blId, latest.id])

  async function run(action: 'preview' | 'send' | 'refresh', task: () => Promise<void>) {
    setBusy(action)
    setError('')
    try {
      await task()
    } catch (exception) {
      setError(errorText(exception))
    } finally {
      setBusy(null)
    }
  }

  const showPreview = () =>
    run('preview', async () => setPreview(await api.previewSenderNotice(bl.blId)))

  const send = () =>
    run('send', async () => {
      setNotice(await api.requestSenderNotice(bl.blId))
      setPreview(null)
    })

  const refresh = () =>
    run('refresh', async () => {
      const notices = await api.listSenderNotices(bl.blId)
      setNotice(notices.find((n) => n.attemptId === latest.id) ?? null)
    })

  const recipient = bl.receivedFrom ?? 'el remitente'

  return (
    <div className="sender-notice" role="region" aria-label="Aviso al remitente">
      {notice?.status === 'SENT' && (
        <p className="success-message">
          {/* Sin punto final: la hora en es-AR ya termina en "p. m." */}
          Aviso enviado a {notice.recipient} el{' '}
          {dateFormat.format(new Date(notice.sentAt!))}
        </p>
      )}
      {notice?.status === 'PENDING' && (
        <div className="sender-notice-row">
          <p>
            Aviso a {notice.recipient} pendiente de envío.
            {notice.lastError &&
              ` El último intento falló (${notice.lastError}); se reintenta automáticamente.`}
          </p>
          <button
            type="button"
            className="button button-quiet button-small"
            disabled={busy !== null}
            onClick={refresh}
          >
            {busy === 'refresh' ? 'Actualizando…' : 'Actualizar estado'}
          </button>
        </div>
      )}
      {notice?.status === 'FAILED' && (
        <div className="sender-notice-row">
          <p className="error-message">
            No se pudo enviar el aviso a {notice.recipient}: {notice.lastError}
          </p>
          <button
            type="button"
            className="button button-secondary button-small"
            disabled={busy !== null}
            onClick={send}
          >
            {busy === 'send' ? 'Enviando…' : 'Volver a intentar'}
          </button>
        </div>
      )}
      {!notice && !preview && (
        <div className="sender-notice-row">
          <p>
            {latest.status === 'REJECTED'
              ? `Podés pedirle a ${recipient} que corrija el BL. Vas a ver el correo antes de enviarlo.`
              : `Si el documento no se puede leer, podés pedirle a ${recipient} que lo reenvíe.`}
          </p>
          <button
            type="button"
            className="button button-secondary button-small"
            disabled={busy !== null}
            onClick={showPreview}
          >
            {busy === 'preview' ? (
              <>
                <LoaderCircle size={15} className="spin" /> Preparando…
              </>
            ) : (
              <>
                <Send size={15} /> Avisar al remitente
              </>
            )}
          </button>
        </div>
      )}
      {!notice && preview && (
        <div className="sender-notice-preview" role="group" aria-label="Vista previa del aviso">
          <dl>
            <dt>Para</dt>
            <dd>{preview.recipient}</dd>
            <dt>Asunto</dt>
            <dd>{preview.subject}</dd>
          </dl>
          <pre>{preview.body}</pre>
          <div className="approval-confirm-actions">
            <button
              type="button"
              className="button button-primary button-small"
              disabled={busy !== null}
              onClick={send}
            >
              {busy === 'send' ? 'Enviando…' : 'Enviar aviso'}
            </button>
            <button
              type="button"
              className="button button-quiet button-small"
              disabled={busy !== null}
              onClick={() => setPreview(null)}
            >
              Cancelar
            </button>
          </div>
        </div>
      )}
      {error && (
        <p className="error-message" role="alert">
          {error}
        </p>
      )}
    </div>
  )
}
