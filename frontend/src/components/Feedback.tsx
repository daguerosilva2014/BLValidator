import { BookOpen, Check } from 'lucide-react'

export function DemoBanner() {
  return (
    <div className="demo-banner">
      <div className="demo-banner-icon">
        <BookOpen size={17} />
      </div>
      <div>
        <strong>Empresa demo</strong>
        <span>
          {' '}
          Todavía no hay inicio de sesión: los datos se guardan en el servidor
          para una empresa de ejemplo.
        </span>
      </div>
    </div>
  )
}

export function Feedback({ error, notice }: { error: string; notice: string }) {
  return (
    <div className="feedback" aria-live="polite">
      {error && <p className="error-message">{error}</p>}
      {!error && notice && (
        <p className="success-message">
          <Check size={15} /> {notice}
        </p>
      )}
    </div>
  )
}
