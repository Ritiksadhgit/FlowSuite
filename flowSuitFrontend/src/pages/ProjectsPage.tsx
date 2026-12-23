import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { parseApiError } from '../api/client'
import { projectApi } from '../api/projectApi'
import { Alert } from '../components/Alert'
import { Pagination } from '../components/Pagination'
import { Spinner } from '../components/Spinner'
import { useAuth } from '../hooks/useAuth'
import type { PagedResponse, Project, ProjectStatus } from '../types/workspace'
import { formatDate, formatEnumLabel } from '../utils/formatters'

const PROJECT_STATUSES: ProjectStatus[] = ['ACTIVE', 'ON_HOLD', 'COMPLETED', 'ARCHIVED']

interface ProjectFormState {
  name: string
  code: string
  description: string
  status: ProjectStatus
  startDate: string
  dueDate: string
}

const EMPTY_FORM: ProjectFormState = {
  name: '',
  code: '',
  description: '',
  status: 'ACTIVE',
  startDate: '',
  dueDate: '',
}

export function ProjectsPage() {
  const { hasRole } = useAuth()
  const canManageProjects = hasRole('OWNER', 'ADMIN', 'MANAGER')
  const canDeleteProjects = hasRole('OWNER', 'ADMIN')

  const [data, setData] = useState<PagedResponse<Project> | null>(null)
  const [loading, setLoading] = useState(true)
  const [statusFilter, setStatusFilter] = useState<ProjectStatus | ''>('')
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(0)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [successMessage, setSuccessMessage] = useState<string | null>(null)

  const [modalOpen, setModalOpen] = useState(false)
  const [editingProject, setEditingProject] = useState<Project | null>(null)
  const [form, setForm] = useState<ProjectFormState>(EMPTY_FORM)
  const [saving, setSaving] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})

  const [reloadKey, setReloadKey] = useState(0)

  const loadProjects = useCallback(() => {
    setReloadKey((k) => k + 1)
  }, [])

  useEffect(() => {
    let cancelled = false
    projectApi
      .list({ status: statusFilter, search, page, size: 10 })
      .then((response) => {
        if (!cancelled) {
          setData(response)
          setErrorMessage(null)
        }
      })
      .catch((error) => {
        if (!cancelled) {
          setErrorMessage(parseApiError(error, 'Failed to load projects.').message)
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
    setEditingProject(null)
    setForm(EMPTY_FORM)
    setFormError(null)
    setFieldErrors({})
    setModalOpen(true)
  }

  const openEditModal = (project: Project) => {
    setEditingProject(project)
    setForm({
      name: project.name,
      code: project.code,
      description: project.description ?? '',
      status: project.status,
      startDate: project.startDate ?? '',
      dueDate: project.dueDate ?? '',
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
      code: form.code.trim().toUpperCase(),
      description: form.description.trim() || undefined,
      status: form.status,
      startDate: form.startDate || undefined,
      dueDate: form.dueDate || undefined,
    }

    try {
      if (editingProject) {
        await projectApi.update(editingProject.id, payload)
        setSuccessMessage(`Project "${payload.name}" updated.`)
      } else {
        await projectApi.create(payload)
        setSuccessMessage(`Project "${payload.name}" created.`)
      }
      setModalOpen(false)
      await loadProjects()
    } catch (error) {
      const parsed = parseApiError(error, 'Could not save project.')
      setFormError(parsed.message)
      setFieldErrors(parsed.fieldErrors)
    } finally {
      setSaving(false)
    }
  }

  const handleStatusChange = async (projectId: number, status: ProjectStatus) => {
    setErrorMessage(null)
    try {
      await projectApi.updateStatus(projectId, status)
      setSuccessMessage('Project status updated.')
      await loadProjects()
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Failed to update project status.').message)
    }
  }

  const handleDelete = async (project: Project) => {
    if (!window.confirm(`Delete project "${project.name}" and all its tasks?`)) {
      return
    }
    setErrorMessage(null)
    try {
      await projectApi.remove(project.id)
      setSuccessMessage(`Project "${project.name}" deleted.`)
      await loadProjects()
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Failed to delete project.').message)
    }
  }

  return (
    <div className="page-container">
      <div className="page-header">
        <div>
          <h1>Projects</h1>
          <p className="page-subtitle">
            Manage workspace initiatives, track timelines, and drill into tasks.
          </p>
        </div>
        {canManageProjects && (
          <div className="header-actions">
            <button type="button" className="btn btn-primary" onClick={openCreateModal}>
              + New Project
            </button>
          </div>
        )}
      </div>

      {errorMessage && (
        <Alert variant="error">
          {errorMessage}{' '}
          {errorMessage.toLowerCase().includes('limit') && hasRole('OWNER', 'ADMIN') && (
            <Link to="/billing" className="text-link">
              Upgrade plan →
            </Link>
          )}
        </Alert>
      )}
      {successMessage && <Alert variant="success">{successMessage}</Alert>}

      <div className="filter-bar">
        <div className="form-field">
          <label htmlFor="project-search">Search</label>
          <input
            id="project-search"
            type="text"
            placeholder="Search by name or code..."
            value={search}
            onChange={(e) => {
              setSearch(e.target.value)
              setPage(0)
            }}
          />
        </div>
        <div className="form-field">
          <label htmlFor="project-status-filter">Status</label>
          <select
            id="project-status-filter"
            value={statusFilter}
            onChange={(e) => {
              setStatusFilter(e.target.value as ProjectStatus | '')
              setPage(0)
            }}
          >
            <option value="">All statuses</option>
            {PROJECT_STATUSES.map((status) => (
              <option key={status} value={status}>
                {formatEnumLabel(status)}
              </option>
            ))}
          </select>
        </div>
      </div>

      {loading ? (
        <Spinner label="Loading workspace projects..." />
      ) : !data || data.content.length === 0 ? (
        <div className="card empty-state">
          No projects match the current filters.
        </div>
      ) : (
        <>
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Project</th>
                  <th>Code</th>
                  <th>Status</th>
                  <th>Tasks</th>
                  <th>Due Date</th>
                  <th>Owner</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((project) => (
                  <tr key={project.id}>
                    <td>
                      <strong>{project.name}</strong>
                      {project.description && (
                        <div className="stat-meta">{project.description}</div>
                      )}
                    </td>
                    <td>
                      <code>{project.code}</code>
                    </td>
                    <td>
                      {canManageProjects ? (
                        <select
                          aria-label={`Status for ${project.name}`}
                          className="inline-select"
                          value={project.status}
                          onChange={(e) =>
                            void handleStatusChange(project.id, e.target.value as ProjectStatus)
                          }
                        >
                          {PROJECT_STATUSES.map((status) => (
                            <option key={status} value={status}>
                              {formatEnumLabel(status)}
                            </option>
                          ))}
                        </select>
                      ) : (
                        <span className={`badge badge-status-${project.status.toLowerCase()}`}>
                          {formatEnumLabel(project.status)}
                        </span>
                      )}
                    </td>
                    <td>
                      <Link to={`/tasks?projectId=${project.id}`} className="text-link">
                        {project.taskCount} {project.taskCount === 1 ? 'task' : 'tasks'}
                      </Link>
                    </td>
                    <td>{formatDate(project.dueDate)}</td>
                    <td>{project.createdByName}</td>
                    <td>
                      <div className="table-actions">
                        <Link
                          to={`/tasks?projectId=${project.id}`}
                          className="btn btn-secondary btn-sm"
                        >
                          Tasks
                        </Link>
                        {canManageProjects && (
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            onClick={() => openEditModal(project)}
                          >
                            Edit
                          </button>
                        )}
                        {canDeleteProjects && (
                          <button
                            type="button"
                            className="btn btn-danger-outline btn-sm"
                            onClick={() => void handleDelete(project)}
                          >
                            Delete
                          </button>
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
              <h2>{editingProject ? 'Edit Project' : 'Create Project'}</h2>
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
                  <label htmlFor="prj-name">Project Name</label>
                  <input
                    id="prj-name"
                    type="text"
                    value={form.name}
                    onChange={(e) => setForm({ ...form, name: e.target.value })}
                    required
                  />
                  {fieldErrors.name && <span className="field-error">{fieldErrors.name}</span>}
                </div>

                <div className="form-field">
                  <label htmlFor="prj-code">Project Code</label>
                  <input
                    id="prj-code"
                    type="text"
                    value={form.code}
                    placeholder="CORE-1"
                    onChange={(e) => setForm({ ...form, code: e.target.value.toUpperCase() })}
                    required
                  />
                  {fieldErrors.code && <span className="field-error">{fieldErrors.code}</span>}
                </div>
              </div>

              <div className="form-field">
                <label htmlFor="prj-desc">Description</label>
                <textarea
                  id="prj-desc"
                  rows={3}
                  value={form.description}
                  onChange={(e) => setForm({ ...form, description: e.target.value })}
                />
                {fieldErrors.description && (
                  <span className="field-error">{fieldErrors.description}</span>
                )}
              </div>

              <div className="form-grid-2">
                <div className="form-field">
                  <label htmlFor="prj-status">Status</label>
                  <select
                    id="prj-status"
                    value={form.status}
                    onChange={(e) =>
                      setForm({ ...form, status: e.target.value as ProjectStatus })
                    }
                  >
                    {PROJECT_STATUSES.map((status) => (
                      <option key={status} value={status}>
                        {formatEnumLabel(status)}
                      </option>
                    ))}
                  </select>
                </div>

                <div className="form-field">
                  <label htmlFor="prj-start">Start Date</label>
                  <input
                    id="prj-start"
                    type="date"
                    value={form.startDate}
                    onChange={(e) => setForm({ ...form, startDate: e.target.value })}
                  />
                </div>
              </div>

              <div className="form-field">
                <label htmlFor="prj-due">Due Date</label>
                <input
                  id="prj-due"
                  type="date"
                  value={form.dueDate}
                  onChange={(e) => setForm({ ...form, dueDate: e.target.value })}
                />
                {fieldErrors.dueDate && <span className="field-error">{fieldErrors.dueDate}</span>}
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
                  {saving ? 'Saving...' : editingProject ? 'Save Changes' : 'Create Project'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  )
}
