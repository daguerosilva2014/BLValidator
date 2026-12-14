import { useState } from 'react'
import type { FormEvent } from 'react'
import { Anchor } from 'lucide-react'
import { api, errorText } from '../api'
import type { AuthSession } from '../types'
import { Feedback } from './Feedback'

type Mode = 'login' | 'register' | 'recovery'

type Props = {
  onAuthenticated: (session: AuthSession) => void
  notice: string
}

export function AuthPage({ onAuthenticated, notice: initialNotice }: Props) {
  const [mode, setMode] = useState<Mode>('login')
  const [companyName, setCompanyName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [notice, setNotice] = useState(initialNotice)
  const [sending, setSending] = useState(false)

  function changeMode(next: Mode) {
    setMode(next)
    setError('')
    setNotice('')
    setPassword('')
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setSending(true)
    setError('')
    setNotice('')
    try {
      if (mode === 'login') {
        onAuthenticated(await api.login(email.trim(), password))
      } else if (mode === 'register') {
        await api.register(companyName.trim(), email.trim())
        // Mismo mensaje exista o no el email: el correo dice cómo seguir en cada caso.
        setMode('login')
        setCompanyName('')
        setNotice(
          `Te enviamos un correo a ${email.trim()} para confirmar el alta y elegir tu contraseña. El enlace vence en 24 horas.`,
        )
      } else {
        await api.requestPasswordReset(email.trim())
        // Mismo mensaje exista o no la cuenta: no se revela qué emails están registrados.
        setNotice(
          'Si el email corresponde a una cuenta, vas a recibir un enlace para elegir una nueva contraseña.',
        )
      }
    } catch (exception) {
      setError(errorText(exception))
    } finally {
      setSending(false)
    }
  }

  const titles: Record<Mode, [string, string, string]> = {
    login: ['Iniciar sesión', 'Ingresá con tu email y contraseña.', 'Ingresar'],
    register: [
      'Crear empresa',
      'Registrá tu empresa; vas a ser su administrador. Te enviamos un correo para confirmar tu email y elegir la contraseña.',
      'Crear empresa',
    ],
    recovery: [
      'Recuperar contraseña',
      'Te enviamos un enlace para elegir una nueva.',
      'Enviar enlace',
    ],
  }
  const [title, subtitle, action] = titles[mode]

  return (
    <main className="auth-shell">
      <section className="auth-card panel" aria-label={title}>
        <div className="auth-brand">
          <span className="brand-mark">
            <Anchor size={20} strokeWidth={2.2} />
          </span>
          <strong>BL Validator</strong>
        </div>
        <h1>{title}</h1>
        <p className="muted">{subtitle}</p>
        <Feedback error={error} notice={notice} />
        <form className="auth-form" onSubmit={submit}>
          {mode === 'register' && (
            <>
              <label htmlFor="auth-company">Nombre de la empresa</label>
              <input
                id="auth-company"
                required
                maxLength={255}
                value={companyName}
                onChange={(event) => setCompanyName(event.target.value)}
              />
            </>
          )}
          <label htmlFor="auth-email">Email</label>
          <input
            id="auth-email"
            type="email"
            required
            autoComplete="email"
            value={email}
            onChange={(event) => setEmail(event.target.value)}
          />
          {mode === 'login' && (
            <>
              <label htmlFor="auth-password">Contraseña</label>
              <input
                id="auth-password"
                type="password"
                required
                autoComplete="current-password"
                value={password}
                onChange={(event) => setPassword(event.target.value)}
              />
            </>
          )}
          <button
            type="submit"
            className="button button-primary"
            disabled={sending}
          >
            {sending ? 'Enviando…' : action}
          </button>
        </form>
        <div className="auth-links">
          {mode !== 'login' && (
            <button className="text-action" onClick={() => changeMode('login')}>
              Ya tengo cuenta
            </button>
          )}
          {mode === 'login' && (
            <>
              <button
                className="text-action"
                onClick={() => changeMode('recovery')}
              >
                Olvidé mi contraseña
              </button>
              <button
                className="text-action"
                onClick={() => changeMode('register')}
              >
                Crear una empresa
              </button>
            </>
          )}
        </div>
      </section>
    </main>
  )
}
