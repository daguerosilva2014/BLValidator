import { Check } from 'lucide-react'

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
