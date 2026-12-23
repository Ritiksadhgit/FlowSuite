import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { authApi } from '../api/authApi'
import { parseApiError } from '../api/client'
import { Alert } from '../components/Alert'
import { AuthLayout } from '../components/AuthLayout'

export function ForgotPasswordPage() {
  const [email, setEmail] = useState('')
  const [statusMessage, setStatusMessage] = useState<string | null>(null)
  const [devResetToken, setDevResetToken] = useState<string | null>(null)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault()
    setErrorMessage(null)
    setStatusMessage(null)
    setDevResetToken(null)
    setSubmitting(true)

    try {
      const response = await authApi.forgotPassword({ email: email.trim() })
      setStatusMessage(response.message)
      if (response.resetToken) {
        setDevResetToken(response.resetToken)
      }
    } catch (error) {
      const parsed = parseApiError(error, 'Unable to process password reset request.')
      setErrorMessage(parsed.message)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <AuthLayout
      title="Reset your password"
      subtitle="Enter your account email to request a password reset token."
    >
      {errorMessage && <Alert variant="error">{errorMessage}</Alert>}
      {statusMessage && (
        <Alert variant="success">
          <div>{statusMessage}</div>
          {devResetToken && (
            <div className="dev-token-box">
              <span>Dev reset token: </span>
              <code>{devResetToken}</code>
              <div>
                <Link
                  to={`/reset-password?token=${encodeURIComponent(devResetToken)}`}
                  className="text-link"
                >
                  Continue to Reset Password
                </Link>
              </div>
            </div>
          )}
        </Alert>
      )}

      <form className="form-stack" onSubmit={handleSubmit} noValidate>
        <div className="form-field">
          <label htmlFor="forgot-email">Work email</label>
          <input
            id="forgot-email"
            type="email"
            autoComplete="email"
            placeholder="you@company.com"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            required
          />
        </div>

        <button type="submit" className="btn btn-primary btn-full" disabled={submitting}>
          {submitting ? 'Sending instructions...' : 'Send reset instructions'}
        </button>
      </form>

      <div className="auth-footer-links">
        <Link to="/login" className="text-link">
          Back to sign in
        </Link>
        <span>·</span>
        <Link to="/reset-password" className="text-link">
          Have a token?
        </Link>
      </div>
    </AuthLayout>
  )
}
