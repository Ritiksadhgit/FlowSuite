import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { parseApiError } from '../api/client'
import { notificationApi } from '../api/notificationApi'
import { organizationApi } from '../api/organizationApi'
import { projectApi } from '../api/projectApi'
import { taskApi } from '../api/taskApi'
import { usageApi } from '../api/usageApi'
import { Alert } from '../components/Alert'
import { Spinner } from '../components/Spinner'
import { useAuth } from '../hooks/useAuth'
import type { HealthResponse, SubscriptionPlan } from '../types/auth'
import type { LimitUtilizationItem, UsageDashboard } from '../types/workspace'
import { formatDate } from '../utils/formatters'

const PLAN_PRICES: Record<SubscriptionPlan, string> = {
  FREE: '₹0 / month',
  STARTER: '₹499 / month',
  PROFESSIONAL: '₹999 / month',
  ENTERPRISE: '₹2,499 / month',
}

function MeterBar({ label, item }: { label: string; item: LimitUtilizationItem }) {
  const fillClass =
    item.utilizationPercent >= 90
      ? 'progress-fill progress-fill-danger'
      : item.utilizationPercent >= 70
        ? 'progress-fill progress-fill-warn'
        : 'progress-fill'

  return (
    <div className="progress-item">
      <div className="progress-header">
        <span>{label}</span>
        <span>
          {item.unlimited
            ? `${item.used} / Unlimited`
            : `${item.used} / ${item.limit} (${item.utilizationPercent}%)`}
        </span>
      </div>
      <div className="progress-track">
        <div
          className={fillClass}
          style={{ width: `${item.unlimited ? 15 : Math.min(100, item.utilizationPercent)}%` }}
        />
      </div>
    </div>
  )
}

export function DashboardPage() {
  const { user, organization, refreshProfile, hasRole } = useAuth()
  const [health, setHealth] = useState<HealthResponse | null>(null)
  const [usageDashboard, setUsageDashboard] = useState<UsageDashboard | null>(null)
  const [unreadCount, setUnreadCount] = useState<number>(0)
  const [memberProjectCount, setMemberProjectCount] = useState<number>(0)
  const [memberTaskCount, setMemberTaskCount] = useState<number>(0)
  const [loading, setLoading] = useState(true)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)

  const canViewUsage = hasRole('OWNER', 'ADMIN', 'MANAGER')
  const canManageBilling = hasRole('OWNER', 'ADMIN')

  useEffect(() => {
    let cancelled = false

    async function loadOverview() {
      setLoading(true)
      setErrorMessage(null)
      try {
        const [healthResult, unreadResult, profileResult, metricsResult] =
          await Promise.allSettled([
            organizationApi.getHealth(),
            notificationApi.getUnreadCount(),
            refreshProfile(),
            canViewUsage
              ? usageApi.getDashboard()
              : Promise.all([
                  projectApi.list({ page: 0, size: 1 }),
                  taskApi.list({ page: 0, size: 1 }),
                ]),
          ])

        if (cancelled) return

        if (healthResult.status === 'fulfilled') {
          setHealth(healthResult.value)
        }
        if (unreadResult.status === 'fulfilled') {
          setUnreadCount(unreadResult.value.unreadCount)
        }
        if (metricsResult.status === 'fulfilled') {
          if (canViewUsage) {
            setUsageDashboard(metricsResult.value as UsageDashboard)
          } else {
            const [projPage, taskPage] = metricsResult.value as [
              Awaited<ReturnType<typeof projectApi.list>>,
              Awaited<ReturnType<typeof taskApi.list>>,
            ]
            setMemberProjectCount(projPage.totalElements)
            setMemberTaskCount(taskPage.totalElements)
          }
        } else {
          setErrorMessage(
            parseApiError(metricsResult.reason, 'Failed to load workspace overview.').message
          )
        }

        if (profileResult.status === 'rejected' && metricsResult.status === 'fulfilled') {
          setErrorMessage(
            parseApiError(profileResult.reason, 'Failed to refresh workspace profile.').message
          )
        }
      } finally {
        if (!cancelled) {
          setLoading(false)
        }
      }
    }

    void loadOverview()
    return () => {
      cancelled = true
    }
  }, [refreshProfile, canViewUsage])

  if (loading) {
    return <Spinner label="Loading workspace overview..." />
  }

  if (!user || !organization) {
    return (
      <Alert variant="warning" title="Workspace unavailable">
        No active workspace session was found.
      </Alert>
    )
  }

  return (
    <div className="page-container">
      <div className="page-header">
        <div>
          <h1>Workspace Dashboard</h1>
          <p className="page-subtitle">
            Signed in as <strong>{user.fullName}</strong> ({user.email})
          </p>
        </div>
        <div className="header-actions">
          <Link to="/projects" className="btn btn-primary">
            Open Projects
          </Link>
          <Link to="/tasks" className="btn btn-secondary">
            Open Tasks
          </Link>
          {canManageBilling && (
            <Link to="/billing" className="btn btn-secondary">
              Manage Billing
            </Link>
          )}
        </div>
      </div>

      {errorMessage && <Alert variant="error">{errorMessage}</Alert>}

      <section className="stats-grid" aria-label="Workspace summary">
        <article className="card stat-card">
          <div className="stat-label">Active Projects</div>
          <div className="stat-value">
            {usageDashboard ? usageDashboard.totalProjects : memberProjectCount}
          </div>
          <div className="stat-meta">
            {usageDashboard
              ? `${usageDashboard.activeProjects} active · ${usageDashboard.completedProjects} completed`
              : 'Tenant-scoped workspace projects'}
          </div>
        </article>

        <article className="card stat-card">
          <div className="stat-label">Workspace Tasks</div>
          <div className="stat-value">
            {usageDashboard ? usageDashboard.totalTasks : memberTaskCount}
          </div>
          <div className="stat-meta">
            {usageDashboard
              ? `${usageDashboard.pendingTasks} pending · ${usageDashboard.completedTasks} done`
              : 'Assigned and workspace tasks'}
          </div>
        </article>

        <article className="card stat-card">
          <div className="stat-label">Subscription Plan</div>
          <div className="stat-value">{organization.plan}</div>
          <div className="stat-meta">
            {PLAN_PRICES[organization.plan]}
            {usageDashboard ? ` · ${usageDashboard.subscriptionStatus}` : ''}
          </div>
        </article>

        <article className="card stat-card">
          <div className="stat-label">Unread Alerts</div>
          <div className="stat-value">{unreadCount}</div>
          <div className="stat-meta">
            <Link to="/notifications" className="text-link">
              View notifications inbox →
            </Link>
          </div>
        </article>
      </section>

      <section className="two-col-grid">
        {usageDashboard ? (
          <article className="card">
            <div className="modal-header">
              <h2>Plan Limit Utilization</h2>
              <Link to="/usage" className="text-link">
                Full usage details →
              </Link>
            </div>
            <p className="card-desc">
              Live quota utilization for billing cycle {usageDashboard.currentBillingMonth}.
            </p>
            <div className="form-stack">
              <MeterBar label="Team Seats" item={usageDashboard.seats} />
              <MeterBar label="Projects" item={usageDashboard.projects} />
              <MeterBar label="Monthly API Requests" item={usageDashboard.apiRequests} />
            </div>
          </article>
        ) : (
          <article className="card">
            <h2>Quick Workspace Navigation</h2>
            <p className="card-desc">
              Jump directly to your active projects, tasks, and workspace directories.
            </p>
            <div className="detail-list">
              <div>
                <dt>Projects</dt>
                <dd>
                  <Link to="/projects" className="text-link">
                    Browse Projects →
                  </Link>
                </dd>
              </div>
              <div>
                <dt>My & Team Tasks</dt>
                <dd>
                  <Link to="/tasks" className="text-link">
                    View Tasks →
                  </Link>
                </dd>
              </div>
              <div>
                <dt>Customer Directory</dt>
                <dd>
                  <Link to="/customers" className="text-link">
                    View Customers →
                  </Link>
                </dd>
              </div>
              <div>
                <dt>Team Members</dt>
                <dd>
                  <Link to="/team" className="text-link">
                    View Team →
                  </Link>
                </dd>
              </div>
            </div>
          </article>
        )}

        <article className="card">
          <h2>Account & Tenant Status</h2>
          <p className="card-desc">
            Every request is isolated strictly using your authenticated organization context.
          </p>
          <dl className="detail-list">
            <div>
              <dt>Organization</dt>
              <dd>
                {organization.name} (/{organization.slug})
              </dd>
            </div>
            <div>
              <dt>Role</dt>
              <dd>{user.role}</dd>
            </div>
            <div>
              <dt>Backend Health</dt>
              <dd>{health ? `${health.status} (${health.service})` : 'UNKNOWN'}</dd>
            </div>
            <div>
              <dt>Created At</dt>
              <dd>{formatDate(organization.createdAt)}</dd>
            </div>
          </dl>
        </article>
      </section>
    </div>
  )
}
