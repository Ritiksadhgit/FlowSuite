import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { parseApiError } from '../api/client'
import { customerApi } from '../api/customerApi'
import { Alert } from '../components/Alert'
import { Pagination } from '../components/Pagination'
import { Spinner } from '../components/Spinner'
import { useAuth } from '../hooks/useAuth'
import type { Customer, CustomerStatus, PagedResponse } from '../types/workspace'
import { formatDate, formatEnumLabel } from '../utils/formatters'

const CUSTOMER_STATUSES: CustomerStatus[] = ['ACTIVE', 'PROSPECT', 'INACTIVE']

interface CustomerFormState {
  name: string
  email: string
  phone: string
  company: string
  status: CustomerStatus
  notes: string
}

const EMPTY_FORM: CustomerFormState = {
  name: '',
  email: '',
  phone: '',
  company: '',
  status: 'ACTIVE',
  notes: '',
}

export function CustomersPage() {
  const { hasRole } = useAuth()
  const canManage = hasRole('OWNER', 'ADMIN', 'MANAGER')
  const canDelete = hasRole('OWNER', 'ADMIN')

  const [data, setData] = useState<PagedResponse<Customer> | null>(null)
  const [statusFilter, setStatusFilter] = useState<CustomerStatus | ''>('')
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(0)
  const [loading, setLoading] = useState(true)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [successMessage, setSuccessMessage] = useState<string | null>(null)

  const [modalOpen, setModalOpen] = useState(false)
  const [editingCustomer, setEditingCustomer] = useState<Customer | null>(null)
  const [form, setForm] = useState<CustomerFormState>(EMPTY_FORM)
  const [saving, setSaving] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})

  const [reloadKey, setReloadKey] = useState(0)

  const loadCustomers = useCallback(() => {
    setReloadKey((k) => k + 1)
  }, [])

  useEffect(() => {
    let cancelled = false
    customerApi
      .list({ status: statusFilter, search, page, size: 10 })
      .then((response) => {
        if (!cancelled) {
          setData(response)
          setErrorMessage(null)
        }
      })
      .catch((error) => {
        if (!cancelled) {
          setErrorMessage(parseApiError(error, 'Failed to load customers.').message)
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [statusFilter, search, page, reloadKey])

  const openCreateModal = () => {
    setEditingCustomer(null)
    setForm(EMPTY_FORM)
    setFormError(null)
    setFieldErrors({})
    setModalOpen(true)
  }

  const openEditModal = (customer: Customer) => {
    setEditingCustomer(customer)
    setForm({
      name: customer.name,
      email: customer.email,
      phone: customer.phone ?? '',
      company: customer.company ?? '',
      status: customer.status,
      notes: customer.notes ?? '',
    })
    setFormError(null)
    setFieldErrors({})
    setModalOpen(true)
  }

  const handleSave = async (event: FormEvent) => {
    event.preventDefault()
    setFormError(null)
    setFieldErrors({})
    setSaving(true)

    const payload = {
      name: form.name.trim(),
      email: form.email.trim(),
      phone: form.phone.trim() || undefined,
      company: form.company.trim() || undefined,
      status: form.status,
      notes: form.notes.trim() || undefined,
    }

    try {
      if (editingCustomer) {
        await customerApi.update(editingCustomer.id, payload)
        setSuccessMessage(`Customer "${payload.name}" updated.`)
      } else {
        await customerApi.create(payload)
        setSuccessMessage(`Customer "${payload.name}" added.`)
      }
      setModalOpen(false)
      await loadCustomers()
    } catch (error) {
      const parsed = parseApiError(error, 'Could not save customer.')
      setFormError(parsed.message)
      setFieldErrors(parsed.fieldErrors)
    } finally {
      setSaving(false)
    }
  }

  const handleDelete = async (customer: Customer) => {
    if (!window.confirm(`Delete customer "${customer.name}"?`)) {
      return
    }
    setErrorMessage(null)
    try {
      await customerApi.remove(customer.id)
      setSuccessMessage(`Customer "${customer.name}" removed.`)
      await loadCustomers()
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Failed to delete customer.').message)
    }
  }

  return (
    <div className="page-container">
      <div className="page-header">
        <div>
          <h1>Customers</h1>
          <p className="page-subtitle">
            Tenant-isolated CRM customer records for your workspace.
          </p>
        </div>
        {canManage && (
          <div className="header-actions">
            <button type="button" className="btn btn-primary" onClick={openCreateModal}>
              + Add Customer
            </button>
          </div>
        )}
      </div>

      {errorMessage && <Alert variant="error">{errorMessage}</Alert>}
      {successMessage && <Alert variant="success">{successMessage}</Alert>}

      <div className="filter-bar">
        <div className="form-field">
          <label htmlFor="cust-search">Search</label>
          <input
            id="cust-search"
            type="text"
            placeholder="Search by name, email, or company..."
            value={search}
            onChange={(e) => {
              setSearch(e.target.value)
              setPage(0)
            }}
          />
        </div>
        <div className="form-field">
          <label htmlFor="cust-status-filter">Status</label>
          <select
            id="cust-status-filter"
            value={statusFilter}
            onChange={(e) => {
              setStatusFilter(e.target.value as CustomerStatus | '')
              setPage(0)
            }}
          >
            <option value="">All statuses</option>
            {CUSTOMER_STATUSES.map((status) => (
              <option key={status} value={status}>
                {formatEnumLabel(status)}
              </option>
            ))}
          </select>
        </div>
      </div>

      {loading ? (
        <Spinner label="Loading customers..." />
      ) : !data || data.content.length === 0 ? (
        <div className="card empty-state">No customers match your filters.</div>
      ) : (
        <>
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Email</th>
                  <th>Company</th>
                  <th>Phone</th>
                  <th>Status</th>
                  <th>Added</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((customer) => (
                  <tr key={customer.id}>
                    <td>
                      <strong>{customer.name}</strong>
                      {customer.notes && <div className="stat-meta">{customer.notes}</div>}
                    </td>
                    <td>{customer.email}</td>
                    <td>{customer.company ?? '—'}</td>
                    <td>{customer.phone ?? '—'}</td>
                    <td>
                      <span className={`badge badge-status-${customer.status.toLowerCase()}`}>
                        {formatEnumLabel(customer.status)}
                      </span>
                    </td>
                    <td>{formatDate(customer.createdAt)}</td>
                    <td>
                      <div className="table-actions">
                        {canManage ? (
                          <>
                            <button
                              type="button"
                              className="btn btn-secondary btn-sm"
                              onClick={() => openEditModal(customer)}
                            >
                              Edit
                            </button>
                            {canDelete && (
                              <button
                                type="button"
                                className="btn btn-danger-outline btn-sm"
                                onClick={() => void handleDelete(customer)}
                              >
                                Delete
                              </button>
                            )}
                          </>
                        ) : (
                          <span className="stat-meta">Read-only</span>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <Pagination
            page={data.page}
            totalPages={data.totalPages}
            totalElements={data.totalElements}
            first={data.first}
            last={data.last}
            onPageChange={setPage}
          />
        </>
      )}

      {modalOpen && (
        <div className="modal-backdrop" role="dialog" aria-modal="true">
          <div className="modal-panel">
            <div className="modal-header">
              <h2>{editingCustomer ? 'Edit Customer' : 'Add Customer'}</h2>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={() => setModalOpen(false)}
              >
                Close
              </button>
            </div>

            {formError && <Alert variant="error">{formError}</Alert>}

            <form className="form-stack" onSubmit={handleSave} noValidate>
              <div className="form-grid-2">
                <div className="form-field">
                  <label htmlFor="cust-name">Name</label>
                  <input
                    id="cust-name"
                    type="text"
                    value={form.name}
                    onChange={(e) => setForm({ ...form, name: e.target.value })}
                    required
                  />
                  {fieldErrors.name && <span className="field-error">{fieldErrors.name}</span>}
                </div>

                <div className="form-field">
                  <label htmlFor="cust-email">Email</label>
                  <input
                    id="cust-email"
                    type="email"
                    value={form.email}
                    onChange={(e) => setForm({ ...form, email: e.target.value })}
                    required
                  />
                  {fieldErrors.email && <span className="field-error">{fieldErrors.email}</span>}
                </div>
              </div>

              <div className="form-grid-2">
                <div className="form-field">
                  <label htmlFor="cust-company">Company</label>
                  <input
                    id="cust-company"
                    type="text"
                    value={form.company}
                    onChange={(e) => setForm({ ...form, company: e.target.value })}
                  />
                </div>

                <div className="form-field">
                  <label htmlFor="cust-phone">Phone</label>
                  <input
                    id="cust-phone"
                    type="text"
                    value={form.phone}
                    onChange={(e) => setForm({ ...form, phone: e.target.value })}
                  />
                </div>
              </div>

              <div className="form-field">
                <label htmlFor="cust-status">Status</label>
                <select
                  id="cust-status"
                  value={form.status}
                  onChange={(e) =>
                    setForm({ ...form, status: e.target.value as CustomerStatus })
                  }
                >
                  {CUSTOMER_STATUSES.map((status) => (
                    <option key={status} value={status}>
                      {formatEnumLabel(status)}
                    </option>
                  ))}
                </select>
              </div>

              <div className="form-field">
                <label htmlFor="cust-notes">Notes</label>
                <textarea
                  id="cust-notes"
                  rows={3}
                  value={form.notes}
                  onChange={(e) => setForm({ ...form, notes: e.target.value })}
                />
              </div>

              <div className="modal-footer">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setModalOpen(false)}
                >
                  Cancel
                </button>
                <button type="submit" className="btn btn-primary" disabled={saving}>
                  {saving ? 'Saving...' : editingCustomer ? 'Save Changes' : 'Add Customer'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  )
}
