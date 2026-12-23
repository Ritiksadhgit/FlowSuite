import { useEffect, useState } from 'react'
import { auditApi } from '../api/auditApi'
import { parseApiError } from '../api/client'
import { teamApi } from '../api/teamApi'
import { Alert } from '../components/Alert'
import { Pagination } from '../components/Pagination'
import { Spinner } from '../components/Spinner'
import type { User } from '../types/auth'
import type { AuditAction, AuditEntityType, AuditLog, PagedResponse } from '../types/workspace'
import { formatDateTime, formatEnumLabel } from '../utils/formatters'

const AUDIT_ACTIONS: AuditAction[] = [
  'USER_REGISTERED',
  'USER_LOGIN_SUCCESS',
  'USER_LOGIN_FAILED',
  'USER_LOGOUT',
  'PASSWORD_RESET_REQUESTED',
  'PASSWORD_RESET_COMPLETED',
  'ORGANIZATION_CREATED',
  'ORGANIZATION_UPDATED',
  'PROJECT_CREATED',
  'PROJECT_UPDATED',
  'PROJECT_STATUS_UPDATED',
  'PROJECT_DELETED',
  'TASK_CREATED',
  'TASK_UPDATED',
  'TASK_STATUS_UPDATED',
  'TASK_DELETED',
  'CUSTOMER_CREATED',
  'CUSTOMER_UPDATED',
  'CUSTOMER_DELETED',
  'TEAM_MEMBER_INVITED',
  'TEAM_INVITATION_REVOKED',
  'TEAM_INVITATION_ACCEPTED',
  'TEAM_MEMBER_ROLE_UPDATED',
  'TEAM_MEMBER_STATUS_UPDATED',
  'TEAM_MEMBER_DEACTIVATED',
  'BILLING_CHECKOUT_INITIATED',
  'SUBSCRIPTION_UPGRADED',
  'SUBSCRIPTION_DOWNGRADED',
  'SUBSCRIPTION_TRIAL_STARTED',
  'SUBSCRIPTION_CANCELED',
  'SUBSCRIPTION_REACTIVATED',
  'BILLING_CHECKOUT_COMPLETED',
  'BILLING_PAYMENT_SUCCEEDED',
  'BILLING_PAYMENT_FAILED',
]

const ENTITY_TYPES: AuditEntityType[] = [
  'USER',
  'ORGANIZATION',
  'PROJECT',
  'TASK',
  'CUSTOMER',
  'TEAM_INVITATION',
  'SUBSCRIPTION',
  'BILLING',
]

export function AuditLogsPage() {
  const [data, setData] = useState<PagedResponse<AuditLog> | null>(null)
  const [members, setMembers] = useState<User[]>([])
  const [actionFilter, setActionFilter] = useState<AuditAction | ''>('')
  const [entityTypeFilter, setEntityTypeFilter] = useState<AuditEntityType | ''>('')
  const [userIdFilter, setUserIdFilter] = useState<number | ''>('')
  const [fromDate, setFromDate] = useState('')
  const [toDate, setToDate] = useState('')
  const [page, setPage] = useState(0)
  const [loading, setLoading] = useState(true)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)

  useEffect(() => {
    teamApi
      .listMembers({ page: 0, size: 100 })
      .then((res) => setMembers(res.content))
      .catch(() => {})
  }, [])

  useEffect(() => {
    let cancelled = false
    auditApi
      .list({
        action: actionFilter,
        entityType: entityTypeFilter,
        userId: userIdFilter,
        from: fromDate ? new Date(`${fromDate}T00:00:00.000Z`).toISOString() : undefined,
        to: toDate ? new Date(`${toDate}T23:59:59.999Z`).toISOString() : undefined,
        page,
        size: 15,
      })
      .then((response) => {
        if (!cancelled) {
          setData(response)
          setErrorMessage(null)
        }
      })
      .catch((error) => {
        if (!cancelled) {
          setErrorMessage(parseApiError(error, 'Failed to load audit logs.').message)
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [actionFilter, entityTypeFilter, userIdFilter, fromDate, toDate, page])

  return (
    <div className="page-container">
      <div className="page-header">
        <div>
          <h1>Audit Logs</h1>
          <p className="page-subtitle">
            Immutable security and activity log scoped to your organization (OWNER & ADMIN).
          </p>
        </div>
      </div>

      {errorMessage && <Alert variant="error">{errorMessage}</Alert>}

      <div className="filter-bar">
        <div className="form-field">
          <label htmlFor="audit-action">Action</label>
          <select
            id="audit-action"
            value={actionFilter}
            onChange={(e) => {
              setActionFilter(e.target.value as AuditAction | '')
              setPage(0)
            }}
          >
            <option value="">All actions</option>
            {AUDIT_ACTIONS.map((a) => (
              <option key={a} value={a}>
                {formatEnumLabel(a)}
              </option>
            ))}
          </select>
        </div>

        <div className="form-field">
          <label htmlFor="audit-entity">Entity Type</label>
          <select
            id="audit-entity"
            value={entityTypeFilter}
            onChange={(e) => {
              setEntityTypeFilter(e.target.value as AuditEntityType | '')
              setPage(0)
            }}
          >
            <option value="">All types</option>
            {ENTITY_TYPES.map((t) => (
              <option key={t} value={t}>
                {formatEnumLabel(t)}
              </option>
            ))}
          </select>
        </div>

        <div className="form-field">
          <label htmlFor="audit-user">Actor</label>
          <select
            id="audit-user"
            value={userIdFilter}
            onChange={(e) => {
              setUserIdFilter(e.target.value ? Number(e.target.value) : '')
              setPage(0)
            }}
          >
            <option value="">All users</option>
            {members.map((m) => (
              <option key={m.id} value={m.id}>
                {m.fullName} ({m.email})
              </option>
            ))}
          </select>
        </div>

        <div className="form-field">
          <label htmlFor="audit-from">From</label>
          <input
            id="audit-from"
            type="date"
            value={fromDate}
            onChange={(e) => {
              setFromDate(e.target.value)
              setPage(0)
            }}
          />
        </div>

        <div className="form-field">
          <label htmlFor="audit-to">To</label>
          <input
            id="audit-to"
            type="date"
            value={toDate}
            onChange={(e) => {
              setToDate(e.target.value)
              setPage(0)
            }}
          />
        </div>
      </div>

      {loading ? (
        <Spinner label="Loading audit trail..." />
      ) : !data || data.content.length === 0 ? (
        <div className="card empty-state">No audit events match the selected filters.</div>
      ) : (
        <>
          <div className="table-wrapper">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Timestamp</th>
                  <th>Actor</th>
                  <th>Action</th>
                  <th>Entity</th>
                  <th>Summary</th>
                  <th>IP Address</th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((entry) => (
                  <tr key={entry.id}>
                    <td style={{ whiteSpace: 'nowrap' }}>{formatDateTime(entry.createdAt)}</td>
                    <td>{entry.actorEmail ?? (entry.userId ? `User #${entry.userId}` : 'System')}</td>
                    <td>
                      <code>{entry.action}</code>
                    </td>
                    <td>
                      {entry.entityType}
                      {entry.entityId != null ? ` #${entry.entityId}` : ''}
                    </td>
                    <td>{entry.summary}</td>
                    <td>{entry.ipAddress ?? '—'}</td>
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
    </div>
  )
}
