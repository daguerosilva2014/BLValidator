import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { Check, LoaderCircle, Mail, Plus, TriangleAlert, X } from 'lucide-react'
import { api, errorText } from '../api'
import type { MailboxInput } from '../api'
import type { ConnectionTestResult, Mailbox } from '../types'
import { Feedback } from './Feedback'

const DEFAULT_PORT = 993
const DEFAULT_FOLDER = 'INBOX'
const DEFAULT_SMTP_PORT = 465

const dateFormat = new Intl.DateTimeFormat('es-AR', {
  dateStyle: 'short',
  timeStyle: 'short',
})

function MailboxStatus({ mailbox }: { mailbox: Mailbox }) {
  if (mailbox.lastError) {
    return (
      <span className="mailbox-status mailbox-status-error">
        <TriangleAlert size={14} /> {mailbox.lastError}
      </span>
    )
  }
  if (!mailbox.lastCheckedAt) {
    return <span className="mailbox-status muted">Sin revisar todavía</span>
  }
  return (
    <span className="mailbox-status mailbox-status-ok">
      <Check size={14} /> Revisada el {dateFormat.format(new Date(mailbox.lastCheckedAt))}
    </span>
  )
}

export function MailboxesPage() {
  const [mailboxes, setMailboxes] = useState<Mailbox[]>([])
  const [loading, setLoading] = useState(true)
  const [showForm, setShowForm] = useState(false)
  const [editingId, setEditingId] = useState<string | null>(null)
  const [name, setName] = useState('')
  const [host, setHost] = useState('')
  const [port, setPort] = useState(String(DEFAULT_PORT))
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [folder, setFolder] = useState(DEFAULT_FOLDER)
  const [smtpHost, setSmtpHost] = useState('')
  const [smtpPort, setSmtpPort] = useState(String(DEFAULT_SMTP_PORT))
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [testingId, setTestingId] = useState<string | null>(null)
  const [testResults, setTestResults] = useState<Record<string, ConnectionTestResult>>({})
  const [confirmingDeleteId, setConfirmingDeleteId] = useState<string | null>(null)

  async function load() {
    try {
      setMailboxes(await api.listMailboxes())
    } catch (exception) {
      setError(errorText(exception))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    void load()
  }, [])

  function startForm(mailbox?: Mailbox) {
    setEditingId(mailbox?.id ?? null)
    setName(mailbox?.name ?? '')
    setHost(mailbox?.host ?? '')
    setPort(String(mailbox?.port ?? DEFAULT_PORT))
    setUsername(mailbox?.username ?? '')
    setPassword('')
    setFolder(mailbox?.folder ?? DEFAULT_FOLDER)
    setSmtpHost(mailbox?.smtpHost ?? '')
    setSmtpPort(String(mailbox?.smtpPort ?? DEFAULT_SMTP_PORT))
    setShowForm(true)
    setError('')
    setNotice('')
  }

  function closeForm() {
    setShowForm(false)
    setPassword('')
    setError('')
  }

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const input: MailboxInput = {
      name: name.trim(),
      host: host.trim(),
      port: Number(port),
      username: username.trim(),
      folder: folder.trim() || DEFAULT_FOLDER,
    }
    // Sin servidor SMTP no se envía: el backend deja la casilla solo de lectura (o le quita el SMTP al editar).
    if (smtpHost.trim()) {
      input.smtpHost = smtpHost.trim()
      input.smtpPort = Number(smtpPort) || DEFAULT_SMTP_PORT
    }
    if (!input.name || !input.host || !input.username || !port) {
      setError('Completá el nombre, el servidor, el puerto y el usuario.')
      return
    }
    // Al editar, una contraseña vacía no se envía: el backend conserva la guardada.
    if (password) {
      input.password = password
    } else if (!editingId) {
      setError('Ingresá la contraseña de la casilla.')
      return
    }
    setSaving(true)
    setError('')
    setNotice('')
    try {
      if (editingId) {
        await api.updateMailbox(editingId, input)
      } else {
        await api.createMailbox(input)
      }
      await load()
      setNotice(editingId ? 'Casilla actualizada.' : 'Casilla agregada.')
      setShowForm(false)
      setEditingId(null)
      setPassword('')
    } catch (exception) {
      setError(errorText(exception))
    } finally {
      setSaving(false)
    }
  }

  async function testConnection(id: string) {
    setTestingId(id)
    setError('')
    try {
      const result = await api.testMailboxConnection(id)
      setTestResults((current) => ({ ...current, [id]: result }))
    } catch (exception) {
      setError(errorText(exception))
    } finally {
      setTestingId(null)
    }
  }

  async function remove(id: string) {
    setSaving(true)
    setError('')
    setNotice('')
    try {
      await api.deleteMailbox(id)
      setConfirmingDeleteId(null)
      await load()
      setNotice('Casilla eliminada.')
    } catch (exception) {
      setError(errorText(exception))
    } finally {
      setSaving(false)
    }
  }

  return (
    <>
      <div className="page-header">
        <div>
          <h1>Casillas</h1>
          <p>
            Los BL que lleguen como PDF adjunto a estas casillas se procesan solos.
          </p>
        </div>
        <button className="button button-primary" onClick={() => startForm()}>
          <Plus size={17} /> Nueva casilla
        </button>
      </div>
      <Feedback error={error} notice={notice} />
      <section className="panel mailboxes-panel" aria-label="Lista de casillas">
        <div className="panel-header mailboxes-header">
          <div>
            <h2>Casillas de correo</h2>
            <p>
              Se revisan cada 2 minutos. Se procesan los correos no leídos que
              lleguen después de agregar la casilla: usá una casilla o carpeta
              dedicada, porque un correo que alguien lea antes no se procesa.
            </p>
          </div>
          <span className="count-badge">{mailboxes.length}</span>
        </div>
        {showForm && (
          <form className="inline-form mailbox-form" onSubmit={save} aria-label="Datos de la casilla">
            <div className="form-title">
              <strong>{editingId ? 'Editar casilla' : 'Nueva casilla'}</strong>
              <button
                type="button"
                className="icon-button"
                aria-label="Cerrar formulario"
                onClick={closeForm}
              >
                <X size={17} />
              </button>
            </div>
            <div className="form-grid mailbox-grid">
              <div>
                <label htmlFor="mailbox-name">Nombre</label>
                <input
                  id="mailbox-name"
                  value={name}
                  onChange={(event) => setName(event.target.value)}
                  placeholder="Ej. BL de importación"
                />
              </div>
              <div>
                <label htmlFor="mailbox-host">Servidor IMAP</label>
                <input
                  id="mailbox-host"
                  value={host}
                  onChange={(event) => setHost(event.target.value)}
                  placeholder="imap.tuempresa.com"
                  autoComplete="off"
                />
              </div>
              <div>
                <label htmlFor="mailbox-port">Puerto</label>
                <input
                  id="mailbox-port"
                  type="number"
                  min={1}
                  max={65535}
                  value={port}
                  onChange={(event) => setPort(event.target.value)}
                />
              </div>
              <div>
                <label htmlFor="mailbox-username">Usuario</label>
                <input
                  id="mailbox-username"
                  value={username}
                  onChange={(event) => setUsername(event.target.value)}
                  placeholder="bl@tuempresa.com"
                  autoComplete="off"
                />
              </div>
              <div>
                <label htmlFor="mailbox-password">Contraseña</label>
                <input
                  id="mailbox-password"
                  type="password"
                  value={password}
                  onChange={(event) => setPassword(event.target.value)}
                  placeholder={
                    editingId ? 'Dejala vacía para conservar la actual' : ''
                  }
                  autoComplete="new-password"
                />
              </div>
              <div>
                <label htmlFor="mailbox-folder">Carpeta</label>
                <input
                  id="mailbox-folder"
                  value={folder}
                  onChange={(event) => setFolder(event.target.value)}
                />
              </div>
              <div className="mailbox-smtp-host">
                <label htmlFor="mailbox-smtp-host">Servidor SMTP (opcional)</label>
                <input
                  id="mailbox-smtp-host"
                  value={smtpHost}
                  onChange={(event) => setSmtpHost(event.target.value)}
                  placeholder="smtp.tuempresa.com"
                  autoComplete="off"
                />
              </div>
              <div>
                <label htmlFor="mailbox-smtp-port">Puerto SMTP</label>
                <input
                  id="mailbox-smtp-port"
                  type="number"
                  min={1}
                  max={65535}
                  value={smtpPort}
                  disabled={!smtpHost.trim()}
                  onChange={(event) => setSmtpPort(event.target.value)}
                />
              </div>
            </div>
            <p className="form-hint">
              Solo conexiones seguras (IMAPS, normalmente el puerto 993). Gmail y
              Outlook requieren una contraseña de aplicación. La contraseña se
              guarda cifrada y nunca se vuelve a mostrar.
            </p>
            <p className="form-hint">
              Con el SMTP, la casilla también puede responderle al remitente de un
              BL con errores, con el mismo usuario y contraseña. Solo SMTPS
              (normalmente el puerto 465; en Gmail, smtp.gmail.com).
            </p>
            <div className="form-actions">
              <button type="button" className="button button-quiet" onClick={closeForm}>
                Cancelar
              </button>
              <button
                type="submit"
                className="button button-primary button-small"
                disabled={saving}
              >
                {editingId ? 'Guardar cambios' : 'Agregar casilla'}
              </button>
            </div>
          </form>
        )}
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Casilla</th>
                <th>Cuenta</th>
                <th>Último sondeo</th>
                <th>
                  <span className="sr-only">Acciones</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {loading && (
                <tr>
                  <td colSpan={4} className="muted">
                    Cargando casillas…
                  </td>
                </tr>
              )}
              {!loading && mailboxes.length === 0 && (
                <tr>
                  <td colSpan={4} className="muted">
                    Todavía no hay casillas.
                  </td>
                </tr>
              )}
              {mailboxes.map((mailbox) => {
                const result = testResults[mailbox.id]
                return (
                  <tr key={mailbox.id}>
                    <td>
                      <div className="table-name">
                        <span className="table-icon">
                          <Mail size={16} />
                        </span>
                        <strong>{mailbox.name}</strong>
                      </div>
                    </td>
                    <td>
                      <div className="mailbox-account">
                        <span>{mailbox.username}</span>
                        <small className="muted">
                          {mailbox.host}:{mailbox.port} · {mailbox.folder}
                        </small>
                        <small className="muted">
                          {mailbox.smtpHost
                            ? `Avisos por ${mailbox.smtpHost}:${mailbox.smtpPort}`
                            : 'Sin SMTP: no envía avisos'}
                        </small>
                      </div>
                    </td>
                    <td>
                      <MailboxStatus mailbox={mailbox} />
                      {result && (
                        <p
                          className={
                            result.success ? 'success-message' : 'error-message'
                          }
                        >
                          {result.message}
                        </p>
                      )}
                    </td>
                    <td>
                      {confirmingDeleteId === mailbox.id ? (
                        <div
                          className="table-actions"
                          role="group"
                          aria-label={`Confirmar eliminación de ${mailbox.name}`}
                        >
                          <span className="muted">¿Eliminar?</span>
                          <button
                            className="table-link table-link-danger"
                            disabled={saving}
                            onClick={() => void remove(mailbox.id)}
                          >
                            Confirmar
                          </button>
                          <button
                            className="table-link"
                            onClick={() => setConfirmingDeleteId(null)}
                          >
                            Cancelar
                          </button>
                        </div>
                      ) : (
                        <div className="table-actions">
                          <button
                            className="table-link"
                            disabled={testingId === mailbox.id}
                            onClick={() => void testConnection(mailbox.id)}
                          >
                            {testingId === mailbox.id ? (
                              <>
                                <LoaderCircle size={14} className="spin" /> Probando…
                              </>
                            ) : (
                              'Probar conexión'
                            )}
                          </button>
                          <button className="table-link" onClick={() => startForm(mailbox)}>
                            Editar
                          </button>
                          <button
                            className="table-link table-link-danger"
                            onClick={() => setConfirmingDeleteId(mailbox.id)}
                          >
                            Eliminar
                          </button>
                        </div>
                      )}
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      </section>
    </>
  )
}
