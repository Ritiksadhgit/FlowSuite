import type { ReactNode } from 'react'

type AlertVariant = 'error' | 'success' | 'info' | 'warning'

interface AlertProps {
  variant?: AlertVariant
  title?: string
  children: ReactNode
}

export function Alert({ variant = 'info', title, children }: AlertProps) {
  return (
    <div className={`alert alert-${variant}`} role={variant === 'error' ? 'alert' : 'status'}>
      {title && <div className="alert-title">{title}</div>}
      <div className="alert-body">{children}</div>
    </div>
  )
}
