interface SpinnerProps {
  label?: string
  fullPage?: boolean
}

export function Spinner({ label = 'Loading...', fullPage = false }: SpinnerProps) {
  return (
    <div className={fullPage ? 'spinner-fullpage' : 'spinner-inline'} role="status">
      <span className="spinner-ring" aria-hidden="true" />
      <span className="spinner-label">{label}</span>
    </div>
  )
}
