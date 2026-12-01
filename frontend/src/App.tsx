import { useEffect, useState } from 'react'
import { AuthPage } from './components/AuthPage'
import { ResetPasswordPage } from './components/ResetPasswordPage'
import { Workspace } from './components/Workspace'
import { api, errorText, setUnauthorizedHandler } from './api'
import { clearToken, getToken, saveToken } from './auth'
import type { Account, AuthSession } from './types'

function tokenFromUrl(): string | null {
  return new URLSearchParams(window.location.search).get('token')
}

function App() {
  const [account, setAccount] = useState<Account | null>(null)
  const [checkingSession, setCheckingSession] = useState(() => getToken() !== null)
  const [resetToken, setResetToken] = useState(tokenFromUrl)
  const [notice, setNotice] = useState('')
  const [sessionError, setSessionError] = useState('')

  // Al recargar la página, el token guardado se valida pidiendo los datos de la cuenta.
  // Un 401 lo borra (lo hace api.ts); un error de conexión no, para no cerrar la sesión sin motivo.
  function checkSession() {
    setCheckingSession(true)
    setSessionError('')
    api
      .me()
      .then(setAccount)
      .catch((exception) => {
        if (getToken() !== null) setSessionError(errorText(exception))
      })
      .finally(() => setCheckingSession(false))
  }

  useEffect(() => {
    setUnauthorizedHandler(() => {
      setAccount(null)
      setNotice('Tu sesión terminó. Iniciá sesión nuevamente.')
    })
    if (getToken() !== null) checkSession()
  }, [])

  function signIn(session: AuthSession) {
    saveToken(session.token)
    setNotice('')
    setAccount(session.account)
  }

  function signOut() {
    clearToken()
    setAccount(null)
    setSessionError('')
    setNotice('Cerraste la sesión.')
  }

  async function signOutEverywhere() {
    let message = 'Cerraste la sesión en todos los dispositivos.'
    try {
      await api.logoutEverywhere()
    } catch (exception) {
      message = `Se cerró la sesión en este navegador, pero no en los demás: ${errorText(exception)}`
    }
    clearToken()
    setAccount(null)
    setNotice(message)
  }

  function finishReset(message: string) {
    // Se quita el token de la URL para que no quede en el historial ni se reutilice al recargar.
    window.history.replaceState(null, '', window.location.pathname)
    setResetToken(null)
    clearToken()
    setAccount(null)
    setNotice(message)
  }

  if (resetToken) {
    return <ResetPasswordPage token={resetToken} onDone={finishReset} />
  }
  if (checkingSession) {
    return <p className="muted auth-loading">Cargando…</p>
  }
  if (sessionError) {
    return (
      <main className="auth-shell">
        <section className="auth-card panel load-error">
          <p className="error-message">{sessionError}</p>
          <button className="button button-secondary" onClick={checkSession}>
            Reintentar
          </button>
          <button className="text-action" onClick={signOut}>
            Ir a iniciar sesión
          </button>
        </section>
      </main>
    )
  }
  if (!account) {
    return <AuthPage onAuthenticated={signIn} notice={notice} />
  }
  return (
    <Workspace
      account={account}
      onSignOut={signOut}
      onSignOutEverywhere={signOutEverywhere}
    />
  )
}

export default App
