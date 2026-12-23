import { useCallback, useEffect, useState } from 'react'
import { parseApiError } from '../api/client'
import { notificationApi } from '../api/notificationApi'
import { Alert } from '../components/Alert'
import { Pagination } from '../components/Pagination'
import { Spinner } from '../components/Spinner'
import type {
  NotificationItem,
  NotificationPreference,
  NotificationStatus,
  NotificationType,
  PagedResponse,
  UpdateNotificationPreferencesPayload,
} from '../types/workspace'
import { formatDateTime, formatEnumLabel } from '../utils/formatters'

const NOTIFICATION_TYPES: NotificationType[] = [
  'WELCOME',
  'PASSWORD_RESET_REQUESTED',
  'TEAM_INVITATION_CREATED',
  'TEAM_INVITATION_ACCEPTED',
  'TASK_ASSIGNED',
  'TASK_STATUS_UPDATED',
  'PROJECT_CREATED',
  'PROJECT_UPDATED',
  'SUBSCRIPTION_UPDATED',
  'SUBSCRIPTION_CANCELED',
  'PAYMENT_SUCCEEDED',
  'PAYMENT_FAILED',
]

export function NotificationsPage() {
  const [tab, setTab] = useState<'inbox' | 'preferences'>('inbox')
  const [data, setData] = useState<PagedResponse<NotificationItem> | null>(null)
  const [statusFilter, setStatusFilter] = useState<NotificationStatus | ''>('')
  const [typeFilter, setTypeFilter] = useState<NotificationType | ''>('')
  const [page, setPage] = useState(0)

  const [preferences, setPreferences] = useState<NotificationPreference | null>(null)
  const [loading, setLoading] = useState(true)
  const [savingPrefs, setSavingPrefs] = useState(false)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [successMessage, setSuccessMessage] = useState<string | null>(null)

  const [reloadKey, setReloadKey] = useState(0)

  const loadInbox = useCallback(() => {
    setReloadKey((k) => k + 1)
  }, [])

  useEffect(() => {
    let cancelled = false
    if (tab === 'inbox') {
      notificationApi
        .list({
          status: statusFilter,
          type: typeFilter,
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
            setErrorMessage(parseApiError(error, 'Failed to load notifications.').message)
          }
        })
        .finally(() => {
          if (!cancelled) setLoading(false)
        })
    } else {
      notificationApi
        .getPreferences()
        .then((pref) => {
          if (!cancelled) {
            setPreferences(pref)
            setErrorMessage(null)
          }
        })
        .catch((error) => {
          if (!cancelled) {
            setErrorMessage(
              parseApiError(error, 'Failed to load notification preferences.').message
            )
          }
        })
        .finally(() => {
          if (!cancelled) setLoading(false)
        })
    }
    return () => {
      cancelled = true
    }
  }, [tab, statusFilter, typeFilter, page, reloadKey])

  const handleMarkRead = async (id: number) => {
    setErrorMessage(null)
    try {
      await notificationApi.markAsRead(id)
      await loadInbox()
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Could not mark notification as read.').message)
    }
  }

  const handleMarkAllRead = async () => {
    setErrorMessage(null)
    try {
      const res = await notificationApi.markAllAsRead()
      setSuccessMessage(`Marked ${res.updatedCount} notifications as read.`)
      await loadInbox()
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Could not mark all notifications as read.').message)
    }
  }

  const handleDelete = async (id: number) => {
    setErrorMessage(null)
    try {
      await notificationApi.remove(id)
      setSuccessMessage('Notification deleted.')
      await loadInbox()
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Could not delete notification.').message)
    }
  }

  const togglePreference = async (
    key: keyof UpdateNotificationPreferencesPayload,
    nextValue: boolean
  ) => {
    if (!preferences) return
    setErrorMessage(null)
    setSuccessMessage(null)
    setSavingPrefs(true)
    try {
      const updated = await notificationApi.updatePreferences({ [key]: nextValue })
      setPreferences(updated)
      setSuccessMessage('Notification preferences saved.')
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Could not save preferences.').message)
    } finally {
      setSavingPrefs(false)
    }
  }

  return (
    <div className="page-container">
      <div className="page-header">
        <div>
          <h1>Notifications & Preferences</h1>
          <p className="page-subtitle">
            View personal workspace alerts and configure in-app & email delivery settings.
          </p>
        </div>
        {tab === 'inbox' && (
          <div className="header-actions">
            <button
              type="button"
              className="btn btn-secondary"
              onClick={() => void handleMarkAllRead()}
            >
              Mark all as read
            </button>
          </div>
        )}
      </div>

      {errorMessage && <Alert variant="error">{errorMessage}</Alert>}
      {successMessage && <Alert variant="success">{successMessage}</Alert>}

      <div className="tabs-bar">
        <button
          type="button"
          className={`tab-btn ${tab === 'inbox' ? 'tab-btn-active' : ''}`}
          onClick={() => setTab('inbox')}
        >
          Inbox
        </button>
        <button
          type="button"
          className={`tab-btn ${tab === 'preferences' ? 'tab-btn-active' : ''}`}
          onClick={() => setTab('preferences')}
        >
          Delivery Preferences
        </button>
      </div>

      {tab === 'inbox' ? (
        <>
          <div className="filter-bar">
            <div className="form-field">
              <label htmlFor="notif-status">Status</label>
              <select
                id="notif-status"
                value={statusFilter}
                onChange={(e) => {
                  setStatusFilter(e.target.value as NotificationStatus | '')
                  setPage(0)
                }}
              >
                <option value="">All</option>
                <option value="UNREAD">Unread</option>
                <option value="READ">Read</option>
              </select>
            </div>
            <div className="form-field">
              <label htmlFor="notif-type">Type</label>
              <select
                id="notif-type"
                value={typeFilter}
                onChange={(e) => {
                  setTypeFilter(e.target.value as NotificationType | '')
                  setPage(0)
                }}
              >
                <option value="">All types</option>
                {NOTIFICATION_TYPES.map((t) => (
                  <option key={t} value={t}>
                    {formatEnumLabel(t)}
                  </option>
                ))}
              </select>
            </div>
          </div>

          {loading ? (
            <Spinner label="Loading notifications..." />
          ) : !data || data.content.length === 0 ? (
            <div className="card empty-state">You are all caught up — no notifications found.</div>
          ) : (
            <>
              <div className="card" style={{ padding: 0, overflow: 'hidden' }}>
                {data.content.map((item) => (
                  <div
                    key={item.id}
                    className={`notif-item ${!item.read ? 'notif-item-unread' : ''}`}
                  >
                    <div>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                        <strong>{item.title}</strong>
                        <span className="badge badge-muted">{formatEnumLabel(item.type)}</span>
                      </div>
                      <p className="stat-meta" style={{ marginTop: 4 }}>
                        {item.message}
                      </p>
                      <div className="stat-meta" style={{ marginTop: 6 }}>
                        {formatDateTime(item.createdAt)}
                        {item.readAt ? ` · Read ${formatDateTime(item.readAt)}` : ''}
                      </div>
                    </div>
                    <div className="table-actions">
                      {!item.read && (
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          onClick={() => void handleMarkRead(item.id)}
                        >
                          Mark read
                        </button>
                      )}
                      <button
                        type="button"
                        className="btn btn-danger-outline btn-sm"
                        onClick={() => void handleDelete(item.id)}
                      >
                        Delete
                      </button>
                    </div>
                  </div>
                ))}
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
        </>
      ) : loading || !preferences ? (
        <Spinner label="Loading notification preferences..." />
      ) : (
        <section className="card">
          <h2>Channel & Category Settings</h2>
          <p className="card-desc">
            Control which workspace events generate in-app notifications and email deliveries.
          </p>

          {(
            [
              ['inAppEnabled', 'In-App Notifications', 'Show alerts inside the FlowSuite bell & inbox'],
              ['emailEnabled', 'Email Notifications', 'Deliver non-critical notifications to your inbox'],
              ['teamNotificationsEnabled', 'Team Activity', 'Member invitations and team join events'],
              ['projectNotificationsEnabled', 'Project Updates', 'Project creation and status updates'],
              ['taskNotificationsEnabled', 'Task Assignments & Status', 'Assigned tasks and status transitions'],
              ['billingNotificationsEnabled', 'Billing & Subscriptions', 'Plan updates, renewals, and invoice events'],
            ] as const
          ).map(([key, label, desc]) => (
            <div className="toggle-row" key={key}>
              <div>
                <strong>{label}</strong>
                <div className="stat-meta">{desc}</div>
              </div>
              <input
                type="checkbox"
                aria-label={label}
                checked={preferences[key]}
                disabled={savingPrefs}
                onChange={(e) => void togglePreference(key, e.target.checked)}
              />
            </div>
          ))}
        </section>
      )}
    </div>
  )
}
