import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router-dom'
import { parseApiError } from '../api/client'
import { projectApi } from '../api/projectApi'
import { taskApi } from '../api/taskApi'
import { teamApi } from '../api/teamApi'
import { Alert } from '../components/Alert'
import { Pagination } from '../components/Pagination'
import { Spinner } from '../components/Spinner'
import { useAuth } from '../hooks/useAuth'
import type { User } from '../types/auth'
import type {
  PagedResponse,
  Project,
  Task,
  TaskPriority,
  TaskStatus,
} from '../types/workspace'
import { formatDate, formatEnumLabel } from '../utils/formatters'

const TASK_STATUSES: TaskStatus[] = ['TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE']
const TASK_PRIORITIES: TaskPriority[] = ['LOW', 'MEDIUM', 'HIGH', 'URGENT']

interface TaskFormState {
  projectId: string
  title: string
  description: string
  status: TaskStatus
  priority: TaskPriority
  assigneeId: string
  dueDate: string
}

const EMPTY_FORM: TaskFormState = {
  projectId: '',
  title: '',
  description: '',
  status: 'TODO',
  priority: 'MEDIUM',
  assigneeId: '',
  dueDate: '',
}

export function TasksPage() {
  const { user, hasRole } = useAuth()
  const [searchParams] = useSearchParams()
  const canManageTasks = hasRole('OWNER', 'ADMIN', 'MANAGER')

  const initialProjectParam = searchParams.get('projectId')
  const [projectFilter, setProjectFilter] = useState<number | ''>(
    initialProjectParam && !Number.isNaN(Number(initialProjectParam))
      ? Number(initialProjectParam)
      : ''
  )
  const [statusFilter, setStatusFilter] = useState<TaskStatus | ''>('')
  const [priorityFilter, setPriorityFilter] = useState<TaskPriority | ''>('')
  const [assigneeFilter, setAssigneeFilter] = useState<number | ''>('')
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(0)

  const [projects, setProjects] = useState<Project[]>([])
  const [members, setMembers] = useState<User[]>([])
  const [data, setData] = useState<PagedResponse<Task> | null>(null)
  const [loading, setLoading] = useState(true)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [successMessage, setSuccessMessage] = useState<string | null>(null)

  const [modalOpen, setModalOpen] = useState(false)
  const [editingTask, setEditingTask] = useState<Task | null>(null)
  const [form, setForm] = useState<TaskFormState>(EMPTY_FORM)
  const [saving, setSaving] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})

  useEffect(() => {
    let cancelled = false
    Promise.all([
      projectApi.list({ page: 0, size: 100 }),
      teamApi.listMembers({ active: true, page: 0, size: 100 }),
    ])
      .then(([prjPage, memberPage]) => {
        if (!cancelled) {
          setProjects(prjPage.content)
          setMembers(memberPage.content)
        }
      })
      .catch(() => {
        // Non-blocking; task listing continues independently
      })
    return () => {
      cancelled = true
    }
  }, [])

  const [reloadKey, setReloadKey] = useState(0)

  const loadTasks = useCallback(() => {
    setReloadKey((k) => k + 1)
  }, [])

  useEffect(() => {
    let cancelled = false
    taskApi
      .list({
        projectId: projectFilter,
        status: statusFilter,
        priority: priorityFilter,
        assigneeId: assigneeFilter,
        search,
        page,
        size: 10,
      })
      .then((response) => {
        if (!cancelled) {
          setData(response)
          setErrorMessage(null)
        }
      })
      .catch((error) => {
        if (!cancelled) {
          setErrorMessage(parseApiError(error, 'Failed to load tasks.').message)
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [projectFilter, statusFilter, priorityFilter, assigneeFilter, search, page, reloadKey])

  const openCreateModal = () => {
    setEditingTask(null)
    setForm({
      ...EMPTY_FORM,
      projectId: projectFilter ? String(projectFilter) : projects[0] ? String(projects[0].id) : '',
    })
    setFormError(null)
    setFieldErrors({})
    setModalOpen(true)
  }

  const openEditModal = (task: Task) => {
    setEditingTask(task)
    setForm({
      projectId: String(task.projectId),
      title: task.title,
      description: task.description ?? '',
      status: task.status,
      priority: task.priority,
      assigneeId: task.assigneeId ? String(task.assigneeId) : '',
      dueDate: task.dueDate ?? '',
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

    try {
      if (editingTask) {
        await taskApi.update(editingTask.id, {
          title: form.title.trim(),
          description: form.description.trim() || undefined,
          status: form.status,
          priority: form.priority,
          assigneeId: form.assigneeId ? Number(form.assigneeId) : null,
          dueDate: form.dueDate || undefined,
        })
        setSuccessMessage('Task updated successfully.')
      } else {
        await taskApi.create({
          projectId: form.projectId ? Number(form.projectId) : undefined,
          title: form.title.trim(),
          description: form.description.trim() || undefined,
          status: form.status,
          priority: form.priority,
          assigneeId: form.assigneeId ? Number(form.assigneeId) : null,
          dueDate: form.dueDate || undefined,
        })
        setSuccessMessage('Task created successfully.')
      }
      setModalOpen(false)
      await loadTasks()
    } catch (error) {
      const parsed = parseApiError(error, 'Failed to save task.')
      setFormError(parsed.message)
      setFieldErrors(parsed.fieldErrors)
    } finally {
      setSaving(false)
    }
  }

  const handleStatusChange = async (taskId: number, status: TaskStatus) => {
    setErrorMessage(null)
    try {
      await taskApi.updateStatus(taskId, status)
      setSuccessMessage('Task status updated.')
      await loadTasks()
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Failed to update task status.').message)
    }
  }

  const handleDelete = async (task: Task) => {
    if (!window.confirm(`Delete task "${task.title}"?`)) {
      return
    }
    setErrorMessage(null)
    try {
      await taskApi.remove(task.id)
      setSuccessMessage('Task deleted.')
      await loadTasks()
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Failed to delete task.').message)
    }
  }

  const canMemberChangeStatus = (task: Task): boolean => {
    if (canManageTasks) return true
    if (!user) return false
    return task.createdById === user.id || task.assigneeId === user.id
  }

  return (
    <div className="page-container">
      <div className="page-header">
        <div>
          <h1>Tasks</h1>
          <p className="page-subtitle">
            Track deliverables, assign owners, and update execution progress.
          </p>
        </div>
        {canManageTasks && (
          <div className="header-actions">
            <button
              type="button"
              className="btn btn-primary"
              onClick={openCreateModal}
              disabled={projects.length === 0}
            >
              + New Task
            </button>
          </div>
        )}
      </div>

      {errorMessage && <Alert variant="error">{errorMessage}</Alert>}
      {successMessage && <Alert variant="success">{successMessage}</Alert>}

      <div className="filter-bar">
        <div className="form-field">
          <label htmlFor="task-search">Search</label>
          <input
            id="task-search"
            type="text"
            placeholder="Search tasks..."
            value={search}
            onChange={(e) => {
              setSearch(e.target.value)
              setPage(0)
            }}
          />
        </div>
        <div className="form-field">
          <label htmlFor="task-project-filter">Project</label>
          <select
            id="task-project-filter"
            value={projectFilter}
            onChange={(e) => {
              setProjectFilter(e.target.value ? Number(e.target.value) : '')
              setPage(0)
            }}
          >
            <option value="">All projects</option>
            {projects.map((p) => (
              <option key={p.id} value={p.id}>
                {p.code} — {p.name}
              </option>
            ))}
          </select>
        </div>
        <div className="form-field">
          <label htmlFor="task-status-filter">Status</label>
          <select
            id="task-status-filter"
            value={statusFilter}
            onChange={(e) => {
              setStatusFilter(e.target.value as TaskStatus | '')
              setPage(0)
            }}
          >
            <option value="">All statuses</option>
            {TASK_STATUSES.map((s) => (
              <option key={s} value={s}>
                {formatEnumLabel(s)}
              </option>
            ))}
          </select>
        </div>
        <div className="form-field">
          <label htmlFor="task-priority-filter">Priority</label>
          <select
            id="task-priority-filter"
            value={priorityFilter}
            onChange={(e) => {
              setPriorityFilter(e.target.value as TaskPriority | '')
              setPage(0)
            }}
          >
            <option value="">All priorities</option>
            {TASK_PRIORITIES.map((p) => (
              <option key={p} value={p}>
                {formatEnumLabel(p)}
              </option>
            ))}
          </select>
        </div>
        <div className="form-field">
          <label htmlFor="task-assignee-filter">Assignee</label>
          <select
            id="task-assignee-filter"
            value={assigneeFilter}
            onChange={(e) => {
              setAssigneeFilter(e.target.value ? Number(e.target.value) : '')
              setPage(0)
            }}
          >
            <option value="">All members</option>
            {members.map((m) => (
              <option key={m.id} value={m.id}>
                {m.fullName}
              </option>
            ))}
          </select>
        </div>
      </div>

      {loading ? (
        <Spinner label="Loading tasks..." />
      ) : !data || data.content.length === 0 ? (
        <div className="card empty-state">
          No tasks match the current filters.
        </div>
      ) : (
        <>
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Task</th>
                  <th>Project</th>
                  <th>Priority</th>
                  <th>Status</th>
                  <th>Assignee</th>
                  <th>Due Date</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((task) => (
                  <tr key={task.id}>
                    <td>
                      <strong>{task.title}</strong>
                      {task.description && <div className="stat-meta">{task.description}</div>}
                    </td>
                    <td>
                      <code>{task.projectCode}</code>
                    </td>
                    <td>
                      <span className={`badge badge-status-${task.priority.toLowerCase()}`}>
                        {task.priority}
                      </span>
                    </td>
                    <td>
                      {canMemberChangeStatus(task) ? (
                        <select
                          aria-label={`Status for ${task.title}`}
                          className="inline-select"
                          value={task.status}
                          onChange={(e) =>
                            void handleStatusChange(task.id, e.target.value as TaskStatus)
                          }
                        >
                          {TASK_STATUSES.map((s) => (
                            <option key={s} value={s}>
                              {formatEnumLabel(s)}
                            </option>
                          ))}
                        </select>
                      ) : (
                        <span className={`badge badge-status-${task.status.toLowerCase()}`}>
                          {formatEnumLabel(task.status)}
                        </span>
                      )}
                    </td>
                    <td>{task.assigneeName ?? 'Unassigned'}</td>
                    <td>{formatDate(task.dueDate)}</td>
                    <td>
                      {canManageTasks ? (
                        <div className="table-actions">
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            onClick={() => openEditModal(task)}
                          >
                            Edit
                          </button>
                          <button
                            type="button"
                            className="btn btn-danger-outline btn-sm"
                            onClick={() => void handleDelete(task)}
                          >
                            Delete
                          </button>
                        </div>
                      ) : (
                        <span className="stat-meta">View / Update own status</span>
                      )}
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
              <h2>{editingTask ? 'Edit Task' : 'Create Task'}</h2>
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
              {!editingTask && (
                <div className="form-field">
                  <label htmlFor="tsk-project">Project</label>
                  <select
                    id="tsk-project"
                    value={form.projectId}
                    onChange={(e) => setForm({ ...form, projectId: e.target.value })}
                    required
                  >
                    <option value="">Select project</option>
                    {projects.map((p) => (
                      <option key={p.id} value={p.id}>
                        {p.code} — {p.name}
                      </option>
                    ))}
                  </select>
                </div>
              )}

              <div className="form-field">
                <label htmlFor="tsk-title">Title</label>
                <input
                  id="tsk-title"
                  type="text"
                  value={form.title}
                  onChange={(e) => setForm({ ...form, title: e.target.value })}
                  required
                />
                {fieldErrors.title && <span className="field-error">{fieldErrors.title}</span>}
              </div>

              <div className="form-field">
                <label htmlFor="tsk-desc">Description</label>
                <textarea
                  id="tsk-desc"
                  rows={3}
                  value={form.description}
                  onChange={(e) => setForm({ ...form, description: e.target.value })}
                />
              </div>

              <div className="form-grid-2">
                <div className="form-field">
                  <label htmlFor="tsk-status">Status</label>
                  <select
                    id="tsk-status"
                    value={form.status}
                    onChange={(e) => setForm({ ...form, status: e.target.value as TaskStatus })}
                  >
                    {TASK_STATUSES.map((s) => (
                      <option key={s} value={s}>
                        {formatEnumLabel(s)}
                      </option>
                    ))}
                  </select>
                </div>

                <div className="form-field">
                  <label htmlFor="tsk-priority">Priority</label>
                  <select
                    id="tsk-priority"
                    value={form.priority}
                    onChange={(e) =>
                      setForm({ ...form, priority: e.target.value as TaskPriority })
                    }
                  >
                    {TASK_PRIORITIES.map((p) => (
                      <option key={p} value={p}>
                        {formatEnumLabel(p)}
                      </option>
                    ))}
                  </select>
                </div>
              </div>

              <div className="form-grid-2">
                <div className="form-field">
                  <label htmlFor="tsk-assignee">Assignee</label>
                  <select
                    id="tsk-assignee"
                    value={form.assigneeId}
                    onChange={(e) => setForm({ ...form, assigneeId: e.target.value })}
                  >
                    <option value="">Unassigned</option>
                    {members.map((m) => (
                      <option key={m.id} value={m.id}>
                        {m.fullName} ({m.role})
                      </option>
                    ))}
                  </select>
                </div>

                <div className="form-field">
                  <label htmlFor="tsk-due">Due Date</label>
                  <input
                    id="tsk-due"
                    type="date"
                    value={form.dueDate}
                    onChange={(e) => setForm({ ...form, dueDate: e.target.value })}
                  />
                </div>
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
                  {saving ? 'Saving...' : editingTask ? 'Save Changes' : 'Create Task'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  )
}
