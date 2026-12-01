// El token vive en sessionStorage: sobrevive a recargar la página y se borra al cerrar la pestaña.
// Cualquier script de la página podría leerlo, por eso el backend le da una vigencia corta.
const TOKEN_KEY = 'blvalidator.token'

export function getToken(): string | null {
  try {
    return sessionStorage.getItem(TOKEN_KEY)
  } catch {
    return null
  }
}

export function saveToken(token: string) {
  try {
    sessionStorage.setItem(TOKEN_KEY, token)
  } catch {
    // Sin almacenamiento disponible la sesión dura hasta recargar.
  }
}

export function clearToken() {
  try {
    sessionStorage.removeItem(TOKEN_KEY)
  } catch {
    // Nada que limpiar.
  }
}
