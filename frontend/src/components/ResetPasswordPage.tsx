import { useState } from 'react'
import type { FormEvent } from 'react'
import { Anchor } from 'lucide-react'
import { api, errorText } from '../api'
import { Feedback } from './Feedback'

type Props = {
  token: string
  onDone: (message: string) => void
}

/** Sirve tanto para aceptar una invitación como para recuperar una contraseña olvidada. */
export function ResetPasswordPage({ token, onDone }: Props) {
  const [password, setPassword] = useState('')
  const [confirmation, setConfirmation] = useState('')
  const [error, setError] = useState('')
  const [sending, setSending] = useState(false)

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (password !== confirmation) {
      setError('Las contraseñas no coinciden.')
      return
    }
    setSending(true)
    setError('')
    try {
      await api.resetPassword(token, password)
      onDone('Tu contraseña quedó guardada. Ya podés iniciar sesión.')
    } catch (exception) {
      setError(errorText(exception))
    } finally {
      setSending(false)
    }
  }

  return (
    <main className="auth-shell">
      <section className="auth-card panel" aria-label="Elegir contraseña">
        <div className="auth-brand">
          <span className="brand-mark">
            <Anchor size={20} strokeWidth={2.2} />
          </span>
          <strong>BL Validator</strong>
        </div>
        <h1>Elegí tu contraseña</h1>
        <p className="muted">
          El enlace sirve una sola vez. Después vas a poder iniciar sesión.
        </p>
        <Feedback error={error} notice="" />
        <form className="auth-form" onSubmit={submit}>
          <label htmlFor="new-password">Nueva contraseña</label>
          <input
            id="new-password"
            type="password"
            required
            minLength={8}
            autoComplete="new-password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
          />
          <label htmlFor="confirm-password">Repetí la contraseña</label>
          <input
            id="confirm-password"
            type="password"
            required
            autoComplete="new-password"
            value={confirmation}
            onChange={(event) => setConfirmation(event.target.value)}
          />
          <small className="muted">Al menos 8 caracteres.</small>
          <button
            type="submit"
            className="button button-primary"
            disabled={sending}
          >
            {sending ? 'Guardando…' : 'Guardar contraseña'}
          </button>
        </form>
        <div className="auth-links">
          <button
            className="text-action"
            onClick={() => onDone('')}
          >
            Volver a iniciar sesión
          </button>
        </div>
      </section>
    </main>
  )
}
