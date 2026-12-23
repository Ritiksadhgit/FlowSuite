import { useEffect, useState, type FormEvent } from 'react'
import { parseApiError } from '../api/client'
import { organizationApi } from '../api/organizationApi'
import { Alert } from '../components/Alert'
import { Spinner } from '../components/Spinner'
import { useAuth } from '../hooks/useAuth'
import type { Organization } from '../types/auth'

export function OrganizationSettingsPage() {
  const { setOrganization, hasRole } = useAuth()
  const canEdit = hasRole('OWNER', 'ADMIN')

  const [org, setOrg] = useState<Organization | null>(null)
  const [name, setName] = useState('')
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [successMessage, setSuccessMessage] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})

  useEffect(() => {
    let cancelled = false

    async function fetchOrganization() {
      setLoading(true)
      setErrorMessage(null)
      try {
        const current = await organizationApi.getCurrent()
        if (!cancelled) {
          setOrg(current)
          setName(current.name)
          setOrganization(current)
        }
      } catch (error) {
        if (!cancelled) {
          setErrorMessage(parseApiError(error, 'Failed to fetch organization details.').message)
        }
      } finally {
        if (!cancelled) {
          setLoading(false)
        }
      }
    }

    void fetchOrganization()
    return () => {
      cancelled = true
    }
  }, [setOrganization])

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault()
    if (!canEdit) return

    setErrorMessage(null)
    setSuccessMessage(null)
    setFieldErrors({})

    const trimmedName = name.trim()
    if (trimmedName.length < 2) {
      setFieldErrors({ name: 'Organization name must be at least 2 characters.' })
      return
    }

    setSaving(true)
    try {
      const updated = await organizationApi.updateCurrent({ name: trimmedName })
      setOrg(updated)
      setName(updated.name)
      setOrganization(updated)
      setSuccessMessage('Organization details updated successfully.')
    } catch (error) {
      const parsed = parseApiError(error, 'Could not update organization details.')
      setErrorMessage(parsed.message)
      setFieldErrors(parsed.fieldErrors)
    } finally {
      setSaving(false)
    }
  }

  if (loading) {
    return <Spinner label="Loading organization settings..." />
  }

  return (
    <div className="page-container">
      <div className="page-header">
        <div>
          <h1>Organization Settings</h1>
          <p className="page-subtitle">
            Manage your multi-tenant workspace profile and view plan metadata.
          </p>
        </div>
      </div>

      {errorMessage && <Alert variant="error">{errorMessage}</Alert>}
      {successMessage && <Alert variant="success">{successMessage}</Alert>}

      {!canEdit && (
        <Alert variant="info" title="Read-only access">
          Only workspace <strong>OWNER</strong> or <strong>ADMIN</strong> roles can modify
          organization settings.
        </Alert>
      )}

      <div className="two-col-grid">
        <section className="card">
          <h2>Workspace Profile</h2>
          <p className="card-desc">
            Updating your organization name preserves your existing workspace slug.
          </p>

          <form className="form-stack" onSubmit={handleSubmit} noValidate>
            <div className="form-field">
              <label htmlFor="org-name">Organization name</label>
              <input
                id="org-name"
                type="text"
                value={name}
                onChange={(e) => setName(e.target.value)}
                disabled={!canEdit || saving}
                required
              />
              {fieldErrors.name && <span className="field-error">{fieldErrors.name}</span>}
            </div>

            <div className="form-field">
              <label htmlFor="org-slug">Workspace slug</label>
              <input
                id="org-slug"
                type="text"
                value={org?.slug ?? ''}
                disabled
                readOnly
              />
            </div>

            {canEdit && (
              <div>
                <button type="submit" className="btn btn-primary" disabled={saving}>
                  {saving ? 'Saving changes...' : 'Save changes'}
                </button>
              </div>
            )}
          </form>
        </section>

        <section className="card">
          <h2>Workspace Metadata</h2>
          <p className="card-desc">
            Read-only tenant identifiers maintained by the backend.
          </p>
          {org && (
            <dl className="detail-list">
              <div>
                <dt>Tenant ID</dt>
                <dd>#{org.id}</dd>
              </div>
              <div>
                <dt>Current Plan</dt>
                <dd>{org.plan}</dd>
              </div>
              <div>
                <dt>Status</dt>
                <dd>{org.active ? 'Active' : 'Inactive'}</dd>
              </div>
              <div>
                <dt>Provisioned On</dt>
                <dd>{new Date(org.createdAt).toLocaleString()}</dd>
              </div>
            </dl>
          )}
        </section>
      </div>
    </div>
  )
}
