import { useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { authApi } from '../api/authApi'
import { parseApiError } from '../api/client'
import { Alert } from '../components/Alert'
import { AuthLayout } from '../components/AuthLayout'

export function ResetPasswordPage() {
  const [searchParams] = useSearchParams()
  const [token, setToken] = useState(searchParams.get('token') ?? '')
  const [newPassword, setNewPassword] = useState('')
  const [statusMessage, setStatusMessage] = useState<string | null>(null)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [submitting, setSubmitting] = useState(false)

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault()
    setErrorMessage(null)
    setStatusMessage(null)
    setFieldErrors({})
    setSubmitting(true)

    try {
      const response = await authApi.resetPassword({
        token: token.trim(),
        newPassword,
      })
      setStatusMessage(response.message)
      setNewPassword('')
    } catch (error) {
      const parsed = parseApiError(error, 'Failed to reset password.')
      setErrorMessage(parsed.message)
      setFieldErrors(parsed.fieldErrors)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <AuthLayout
      title="Choose a new password"
      subtitle="Paste your reset token and enter a new password (minimum 8 characters)."
    >
      {errorMessage && <Alert variant="error">{errorMessage}</Alert>}
      {statusMessage && (
        <Alert variant="success">
          {statusMessage}{' '}
          <Link to="/login" className="text-link">
            Sign in now
          </Link>
        </Alert>
      )}

      <form className="form-stack" onSubmit={handleSubmit} noValidate>
        <div className="form-field">
          <label htmlFor="reset-token">Reset token</label>
          <input
            id="reset-token"
            type="text"
            placeholder="Paste reset token"
            value={token}
            onChange={(e) => setToken(e.target.value)}
            required
          />
          {fieldErrors.token && <span className="field-error">{fieldErrors.token}</span>}
        </div>

        <div className="form-field">
          <label htmlFor="reset-password">New password</label>
          <input
            id="reset-password"
            type="password"
            autoComplete="new-password"
            placeholder="Minimum 8 characters"
            value={newPassword}
            onChange={(e) => setNewPassword(e.target.value)}
            required
          />
          {fieldErrors.newPassword && (
            <span className="field-error">{fieldErrors.newPassword}</span>
          )}
        </div>

        <button type="submit" className="btn btn-primary btn-full" disabled={submitting}>
          {submitting ? 'Updating password...' : 'Reset password'}
        </button>
      </form>

      <div className="auth-footer-links">
        <Link to="/login" className="text-link">
          Back to sign in
        </Link>
      </div>
    </AuthLayout>
  )
}
