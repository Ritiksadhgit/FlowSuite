import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { parseApiError } from '../api/client'
import { usageApi } from '../api/usageApi'
import { Alert } from '../components/Alert'
import { Pagination } from '../components/Pagination'
import { Spinner } from '../components/Spinner'
import { useAuth } from '../hooks/useAuth'
import type {
  LimitUtilizationItem,
  MonthlyUsageItem,
  PagedResponse,
  UsageDashboard,
} from '../types/workspace'
import { formatDateTime } from '../utils/formatters'

function QuotaMeter({ title, item }: { title: string; item: LimitUtilizationItem }) {
  const fillClass =
    item.utilizationPercent >= 90
      ? 'progress-fill progress-fill-danger'
      : item.utilizationPercent >= 70
        ? 'progress-fill progress-fill-warn'
        : 'progress-fill'

  return (
    <article className="card">
      <div className="progress-item">
        <div className="progress-header">
          <span>{title}</span>
          <span>
            {item.unlimited
              ? `${item.used.toLocaleString()} / Unlimited`
              : `${item.used.toLocaleString()} / ${item.limit.toLocaleString()}`}
          </span>
        </div>
        <div className="progress-track">
          <div
            className={fillClass}
            style={{ width: `${item.unlimited ? 15 : Math.min(100, item.utilizationPercent)}%` }}
          />
        </div>
        <div className="stat-meta">
          {item.unlimited
            ? 'Unlimited plan entitlement'
            : `${item.remaining?.toLocaleString() ?? 0} remaining · ${item.utilizationPercent}% used`}
        </div>
      </div>
    </article>
  )
}

export function UsagePage() {
  const { hasRole } = useAuth()
  const [dashboard, setDashboard] = useState<UsageDashboard | null>(null)
  const [history, setHistory] = useState<PagedResponse<MonthlyUsageItem> | null>(null)
  const [page, setPage] = useState(0)
  const [loading, setLoading] = useState(true)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    Promise.all([usageApi.getDashboard(), usageApi.getHistory(page, 12)])
      .then(([dashData, historyData]) => {
        if (!cancelled) {
          setDashboard(dashData)
          setHistory(historyData)
          setErrorMessage(null)
        }
      })
      .catch((error) => {
        if (!cancelled) {
          setErrorMessage(
            parseApiError(error, 'Failed to load workspace usage analytics.').message
          )
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [page])

  if (loading && !dashboard) {
    return <Spinner label="Loading usage metrics..." />
  }

  return (
    <div className="page-container">
      <div className="page-header">
        <div>
          <h1>Usage & Plan Limits</h1>
          <p className="page-subtitle">
            Monitor team seats, project capacity, task throughput, and monthly API requests.
          </p>
        </div>
        {hasRole('OWNER', 'ADMIN') && (
          <Link to="/billing" className="btn btn-secondary">
            Manage Subscription
          </Link>
        )}
      </div>

      {errorMessage && <Alert variant="error">{errorMessage}</Alert>}

      {dashboard && (
        <>
          <section className="stats-grid">
            <article className="card stat-card">
              <div className="stat-label">Team Members</div>
              <div className="stat-value">{dashboard.totalMembers}</div>
              <div className="stat-meta">
                {dashboard.activeMembers} active · {dashboard.inactiveMembers} inactive
              </div>
            </article>
            <article className="card stat-card">
              <div className="stat-label">Projects</div>
              <div className="stat-value">{dashboard.totalProjects}</div>
              <div className="stat-meta">
                {dashboard.activeProjects} active · {dashboard.completedProjects} completed
              </div>
            </article>
            <article className="card stat-card">
              <div className="stat-label">Tasks</div>
              <div className="stat-value">{dashboard.totalTasks}</div>
              <div className="stat-meta">
                {dashboard.pendingTasks} todo · {dashboard.inProgressTasks} in progress ·{' '}
                {dashboard.completedTasks} done
              </div>
            </article>
            <article className="card stat-card">
              <div className="stat-label">API Requests ({dashboard.currentBillingMonth})</div>
              <div className="stat-value">{dashboard.monthlyApiRequestsUsed.toLocaleString()}</div>
              <div className="stat-meta">
                Plan: {dashboard.plan} ({dashboard.subscriptionStatus})
              </div>
            </article>
          </section>

          <section className="two-col-grid">
            <QuotaMeter title="Seat Utilization" item={dashboard.seats} />
            <QuotaMeter title="Project Utilization" item={dashboard.projects} />
          </section>

          <QuotaMeter title="Monthly API Request Utilization" item={dashboard.apiRequests} />
        </>
      )}

      <section>
        <h2 style={{ marginBottom: 12 }}>Monthly API Usage History</h2>
        {!history || history.content.length === 0 ? (
          <div className="card empty-state">No monthly API usage records recorded yet.</div>
        ) : (
          <>
            <div className="table-wrapper">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Billing Month</th>
                    <th>Requests Used</th>
                    <th>Monthly Quota</th>
                    <th>Utilization</th>
                    <th>Last Request</th>
                  </tr>
                </thead>
                <tbody>
                  {history.content.map((row) => (
                    <tr key={row.usageYearMonth}>
                      <td>
                        <strong>{row.usageYearMonth}</strong>
                      </td>
                      <td>{row.requestCount.toLocaleString()}</td>
                      <td>{row.limitCount.toLocaleString()}</td>
                      <td>{row.utilizationPercent}%</td>
                      <td>{formatDateTime(row.lastRequestAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <Pagination
              page={history.page}
              totalPages={history.totalPages}
              totalElements={history.totalElements}
              first={history.first}
              last={history.last}
              onPageChange={setPage}
            />
          </>
        )}
      </section>
    </div>
  )
}
