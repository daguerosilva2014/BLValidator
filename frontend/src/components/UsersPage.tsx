import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { Plus, UserRound, X } from 'lucide-react'
import { api, errorText } from '../api'
import type { Role, UserSummary } from '../types'
import { Feedback } from './Feedback'

const roleLabels: Record<Role, string> = {
  ADMIN: 'Administrador',
  USER: 'Usuario',
}

function statusLabel(user: UserSummary) {
  if (!user.enabled) return 'Deshabilitado'
  return user.pending ? 'Invitación pendiente' : 'Activo'
}

export function UsersPage({ currentUserId }: { currentUserId: string }) {
  const [users, setUsers] = useState<UserSummary[]>([])
  const [loading, setLoading] = useState(true)
  const [showForm, setShowForm] = useState(false)
  const [email, setEmail] = useState('')
  const [role, setRole] = useState<Role>('USER')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')

  async function load() {
    try {
      setUsers(await api.listUsers())
    } catch (exception) {
      setError(errorText(exception))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    void load()
  }, [])

  async function run(action: () => Promise<unknown>, successNotice: string) {
    setSaving(true)
    setError('')
    setNotice('')
    try {
      await action()
      await load()
      setNotice(successNotice)
      return true
    } catch (exception) {
      setError(errorText(exception))
      return false
    } finally {
      setSaving(false)
    }
  }

  async function invite(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const invited = await run(
      () => api.inviteUser(email.trim(), role),
      'Invitación creada. Mientras no haya envío de correos, el enlace aparece en el log del backend.',
    )
    if (invited) {
      setEmail('')
      setRole('USER')
      setShowForm(false)
    }
  }

  return (
    <>
      <div className="page-header">
        <div>
          <h1>Usuarios</h1>
          <p>Invitá a tu equipo y administrá quién puede ingresar.</p>
        </div>
        <button
          className="button button-primary"
          onClick={() => {
            setShowForm(true)
            setError('')
            setNotice('')
          }}
        >
          <Plus size={17} /> Invitar usuario
        </button>
      </div>
      <Feedback error={error} notice={notice} />
      <section className="carriers-panel panel" aria-label="Lista de usuarios">
        {showForm && (
          <form className="inline-form carrier-form" onSubmit={invite}>
            <div className="form-title">
              <strong>Nueva invitación</strong>
              <button
                type="button"
                className="icon-button"
                aria-label="Cerrar formulario"
                onClick={() => setShowForm(false)}
              >
                <X size={17} />
              </button>
            </div>
            <div className="form-grid">
              <div>
                <label htmlFor="invite-email">Email</label>
                <input
                  id="invite-email"
                  type="email"
                  required
                  value={email}
                  onChange={(event) => setEmail(event.target.value)}
                />
              </div>
              <div>
                <label htmlFor="invite-role">Rol</label>
                <select
                  id="invite-role"
                  value={role}
                  onChange={(event) => setRole(event.target.value as Role)}
                >
                  <option value="USER">Usuario</option>
                  <option value="ADMIN">Administrador</option>
                </select>
              </div>
            </div>
            <p className="form-hint">
              La persona recibe un enlace para elegir su contraseña. Nadie más
              la conoce.
            </p>
            <div className="form-actions">
              <button
                type="button"
                className="button button-quiet"
                onClick={() => setShowForm(false)}
              >
                Cancelar
              </button>
              <button
                type="submit"
                className="button button-primary button-small"
                disabled={saving}
              >
                Enviar invitación
              </button>
            </div>
          </form>
        )}
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Email</th>
                <th>Rol</th>
                <th>Estado</th>
                <th>
                  <span className="sr-only">Acciones</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {!loading && users.length === 0 && (
                <tr>
                  <td colSpan={4} className="muted">
                    Todavía no hay usuarios.
                  </td>
                </tr>
              )}
              {users.map((user) => (
                <tr key={user.id}>
                  <td>
                    <div className="table-name">
                      <span className="table-icon">
                        <UserRound size={16} />
                      </span>
                      <strong>{user.email}</strong>
                    </div>
                  </td>
                  <td>{roleLabels[user.role]}</td>
                  <td>{statusLabel(user)}</td>
                  <td>
                    {user.id !== currentUserId && (
                      <button
                        className="table-link"
                        disabled={saving}
                        onClick={() =>
                          void run(
                            () => api.setUserEnabled(user.id, !user.enabled),
                            user.enabled
                              ? 'Usuario deshabilitado. Sus sesiones se cerraron.'
                              : 'Usuario habilitado.',
                          )
                        }
                      >
                        {user.enabled ? 'Deshabilitar' : 'Habilitar'}
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </>
  )
}
