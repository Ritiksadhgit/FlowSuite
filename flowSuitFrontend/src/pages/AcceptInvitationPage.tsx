import { useState, type FormEvent } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { parseApiError } from '../api/client'
import { teamApi } from '../api/teamApi'
import { Alert } from '../components/Alert'
import { AuthLayout } from '../components/AuthLayout'
import { useAuth } from '../hooks/useAuth'

export function AcceptInvitationPage() {
  const { applySession } = useAuth()
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()

  const [token, setToken] = useState(searchParams.get('token') ?? '')
  const [fullName, setFullName] = useState('')
  const [password, setPassword] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault()
    setErrorMessage(null)
    setFieldErrors({})

    const nextErrors: Record<string, string> = {}
    if (!token.trim()) nextErrors.token = 'Invitation token is required.'
    if (fullName.trim().length < 2) nextErrors.fullName = 'Full name must be at least 2 characters.'
    if (password.length < 8) nextErrors.password = 'Password must be at least 8 characters.'

    if (Object.keys(nextErrors).length > 0) {
      setFieldErrors(nextErrors)
      return
    }

    setSubmitting(true)
    try {
      const response = await teamApi.acceptInvitation({
        token: token.trim(),
        fullName: fullName.trim(),
        password,
      })
      applySession(response)
      navigate('/dashboard', { replace: true })
    } catch (error) {
      const parsed = parseApiError(error, 'Unable to accept invitation.')
      setErrorMessage(parsed.message)
      setFieldErrors(parsed.fieldErrors)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <AuthLayout
      title="Join your workspace"
      subtitle="Accept your team invitation and set your account credentials."
    >
      {errorMessage && <Alert variant="error">{errorMessage}</Alert>}

      <form className="form-stack" onSubmit={handleSubmit} noValidate>
        <div className="form-field">
          <label htmlFor="invite-token">Invitation token</label>
          <input
            id="invite-token"
            type="text"
            value={token}
            onChange={(e) => setToken(e.target.value)}
            placeholder="Paste invitation token"
            disabled={submitting}
            required
          />
          {fieldErrors.token && <span className="field-error">{fieldErrors.token}</span>}
        </div>

        <div className="form-field">
          <label htmlFor="invite-fullname">Your full name</label>
          <input
            id="invite-fullname"
            type="text"
            value={fullName}
            onChange={(e) => setFullName(e.target.value)}
            placeholder="Jane Doe"
            disabled={submitting}
            required
          />
          {fieldErrors.fullName && <span className="field-error">{fieldErrors.fullName}</span>}
        </div>

        <div className="form-field">
          <label htmlFor="invite-password">Create password</label>
          <input
            id="invite-password"
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            placeholder="Minimum 8 characters"
            disabled={submitting}
            required
          />
          {fieldErrors.password && <span className="field-error">{fieldErrors.password}</span>}
        </div>

        <button type="submit" className="btn btn-primary btn-full" disabled={submitting}>
          {submitting ? 'Joining workspace...' : 'Accept invitation & sign in'}
        </button>
      </form>

      <div className="auth-footer-links">
        Already joined?{' '}
        <Link to="/login" className="text-link">
          Sign in
        </Link>
      </div>
    </AuthLayout>
  )
}
