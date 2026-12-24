import { useRef, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { parseApiError } from '../api/client'
import { Alert } from '../components/Alert'
import { AuthLayout } from '../components/AuthLayout'
import { useAuth } from '../hooks/useAuth'

export function RegisterPage() {
  const { register } = useAuth()
  const navigate = useNavigate()
  const submittingRef = useRef(false)

  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [organizationName, setOrganizationName] = useState('')
  const [password, setPassword] = useState('')
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [submitting, setSubmitting] = useState(false)

  const validateClientSide = (): boolean => {
    const errors: Record<string, string> = {}
    if (fullName.trim().length < 2) {
      errors.fullName = 'Full name must be at least 2 characters.'
    }
    if (!email.trim().includes('@')) {
      errors.email = 'Please enter a valid work email address.'
    }
    if (organizationName.trim().length < 2) {
      errors.organizationName = 'Organization name must be at least 2 characters.'
    }
    if (password.length < 8) {
      errors.password = 'Password must be at least 8 characters.'
    }
    setFieldErrors(errors)
    return Object.keys(errors).length === 0
  }

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault()
    if (submittingRef.current) {
      return
    }
    setErrorMessage(null)
    if (!validateClientSide()) {
      return
    }

    submittingRef.current = true
    setSubmitting(true)
    try {
      await register({
        fullName: fullName.trim(),
        email: email.trim(),
        organizationName: organizationName.trim(),
        password,
      })
      navigate('/dashboard', { replace: true })
    } catch (error) {
      const parsed = parseApiError(error, 'Could not create workspace account.')
      setErrorMessage(parsed.message)
      setFieldErrors(parsed.fieldErrors)
    } finally {
      submittingRef.current = false
      setSubmitting(false)
    }
  }

  return (
    <AuthLayout
      title="Create your FlowSuite workspace"
      subtitle="Register an account and provision a new organization on the Free plan."
    >
      {errorMessage && <Alert variant="error">{errorMessage}</Alert>}

      <form className="form-stack" onSubmit={handleSubmit} noValidate>
        <div className="form-field">
          <label htmlFor="reg-fullname">Full name</label>
          <input
            id="reg-fullname"
            type="text"
            autoComplete="name"
            placeholder="Alex Morgan"
            value={fullName}
            onChange={(e) => setFullName(e.target.value)}
            disabled={submitting}
            required
          />
          {fieldErrors.fullName && <span className="field-error">{fieldErrors.fullName}</span>}
        </div>

        <div className="form-field">
          <label htmlFor="reg-email">Work email</label>
          <input
            id="reg-email"
            type="email"
            autoComplete="email"
            placeholder="alex@acme.io"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            disabled={submitting}
            required
          />
          {fieldErrors.email && <span className="field-error">{fieldErrors.email}</span>}
        </div>

        <div className="form-field">
          <label htmlFor="reg-org">Organization / workspace name</label>
          <input
            id="reg-org"
            type="text"
            placeholder="Acme Studios"
            value={organizationName}
            onChange={(e) => setOrganizationName(e.target.value)}
            disabled={submitting}
            required
          />
          {fieldErrors.organizationName && (
            <span className="field-error">{fieldErrors.organizationName}</span>
          )}
        </div>

        <div className="form-field">
          <label htmlFor="reg-password">Password</label>
          <input
            id="reg-password"
            type="password"
            autoComplete="new-password"
            placeholder="Minimum 8 characters"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            disabled={submitting}
            required
          />
          {fieldErrors.password && <span className="field-error">{fieldErrors.password}</span>}
        </div>

        <button type="submit" className="btn btn-primary btn-full" disabled={submitting}>
          {submitting ? 'Creating workspace...' : 'Create workspace'}
        </button>
      </form>

      <div className="auth-footer-links">
        Already have an account?{' '}
        <Link to="/login" className="text-link">
          Sign in
        </Link>
      </div>
    </AuthLayout>
  )
}
