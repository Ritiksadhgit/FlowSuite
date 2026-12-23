import { useCallback, useEffect, useState } from 'react'
import { billingApi } from '../api/billingApi'
import { parseApiError } from '../api/client'
import { Alert } from '../components/Alert'
import { Pagination } from '../components/Pagination'
import { Spinner } from '../components/Spinner'
import { useAuth } from '../hooks/useAuth'
import type { SubscriptionPlan } from '../types/auth'
import type {
  BillingHistoryItem,
  PagedResponse,
  PlanInfo,
  Subscription,
} from '../types/workspace'
import { formatDate, formatDateTime, formatEnumLabel, formatMoney } from '../utils/formatters'

export function BillingPage() {
  const { refreshProfile } = useAuth()
  const [plans, setPlans] = useState<PlanInfo[]>([])
  const [subscription, setSubscription] = useState<Subscription | null>(null)
  const [history, setHistory] = useState<PagedResponse<BillingHistoryItem> | null>(null)
  const [historyPage, setHistoryPage] = useState(0)
  const [startTrial, setStartTrial] = useState(true)

  const [loading, setLoading] = useState(true)
  const [busyAction, setBusyAction] = useState<string | null>(null)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [successMessage, setSuccessMessage] = useState<string | null>(null)

  const [reloadKey, setReloadKey] = useState(0)

  const loadBilling = useCallback(() => {
    setReloadKey((k) => k + 1)
  }, [])

  useEffect(() => {
    let cancelled = false
    Promise.all([
      billingApi.getPlans(),
      billingApi.getSubscription(),
      billingApi.getHistory(historyPage, 10),
    ])
      .then(([plansData, subData, historyData]) => {
        if (!cancelled) {
          setPlans(plansData)
          setSubscription(subData)
          setHistory(historyData)
          setErrorMessage(null)
        }
      })
      .catch((error) => {
        if (!cancelled) {
          setErrorMessage(parseApiError(error, 'Failed to load billing details.').message)
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [historyPage, reloadKey])

  const handleCheckout = async (plan: SubscriptionPlan) => {
    setErrorMessage(null)
    setSuccessMessage(null)
    setBusyAction(`checkout-${plan}`)
    try {
      const session = await billingApi.createCheckoutSession({
        plan,
        startTrial,
        successUrl: `${window.location.origin}/billing/success?session_id={CHECKOUT_SESSION_ID}`,
        cancelUrl: `${window.location.origin}/billing/cancel`,
      })
      if (session.checkoutUrl) {
        window.location.assign(session.checkoutUrl)
        return
      }
      setSuccessMessage(`Checkout session created (${session.sessionId}).`)
      await loadBilling()
    } catch (error) {
      setErrorMessage(
        parseApiError(
          error,
          'Could not initiate Stripe Checkout. Verify Stripe keys or use Switch Plan.'
        ).message
      )
    } finally {
      setBusyAction(null)
    }
  }

  const handleChangePlan = async (plan: SubscriptionPlan) => {
    setErrorMessage(null)
    setSuccessMessage(null)
    setBusyAction(`switch-${plan}`)
    try {
      const updated = await billingApi.changePlan(plan, plan !== 'FREE' && startTrial)
      setSubscription(updated)
      await refreshProfile()
      setSuccessMessage(`Workspace subscription updated to ${updated.plan} (${updated.status}).`)
      await loadBilling()
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Failed to switch subscription plan.').message)
    } finally {
      setBusyAction(null)
    }
  }

  const handleCancel = async (immediate: boolean) => {
    const confirmed = window.confirm(
      immediate
        ? 'Cancel immediately and revert to the FREE plan?'
        : 'Schedule cancellation at the end of the current billing period?'
    )
    if (!confirmed) return

    setErrorMessage(null)
    setSuccessMessage(null)
    setBusyAction('cancel')
    try {
      const updated = await billingApi.cancelSubscription(immediate)
      setSubscription(updated)
      await refreshProfile()
      setSuccessMessage(
        immediate
          ? 'Subscription canceled immediately and reverted to FREE plan.'
          : 'Subscription scheduled for cancellation at period end.'
      )
      await loadBilling()
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Failed to cancel subscription.').message)
    } finally {
      setBusyAction(null)
    }
  }

  const handleReactivate = async () => {
    setErrorMessage(null)
    setSuccessMessage(null)
    setBusyAction('reactivate')
    try {
      const updated = await billingApi.reactivateSubscription()
      setSubscription(updated)
      await refreshProfile()
      setSuccessMessage('Subscription reactivated.')
      await loadBilling()
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Failed to reactivate subscription.').message)
    } finally {
      setBusyAction(null)
    }
  }

  if (loading && !subscription) {
    return <Spinner label="Loading subscription and plans..." />
  }

  return (
    <div className="page-container">
      <div className="page-header">
        <div>
          <h1>Subscription & Billing</h1>
          <p className="page-subtitle">
            Manage workspace plan entitlements, Stripe Checkout sessions, and billing invoices.
          </p>
        </div>
        <div className="header-actions">
          <label className="stat-meta" style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <input
              type="checkbox"
              checked={startTrial}
              onChange={(e) => setStartTrial(e.target.checked)}
            />
            Apply 14-day trial on paid upgrades
          </label>
        </div>
      </div>

      {errorMessage && <Alert variant="error">{errorMessage}</Alert>}
      {successMessage && <Alert variant="success">{successMessage}</Alert>}

      {subscription && (
        <section className="card">
          <div className="modal-header">
            <div>
              <h2>
                Current Subscription:{' '}
                <span className={`badge badge-plan-${subscription.plan.toLowerCase()}`}>
                  {subscription.plan}
                </span>{' '}
                <span className={`badge badge-status-${subscription.status.toLowerCase()}`}>
                  {subscription.status}
                </span>
              </h2>
              <p className="card-desc">
                Monthly charge: {formatMoney(subscription.amountMinorUnits, subscription.currency)}
                {subscription.cancelAtPeriodEnd && ' · Scheduled to cancel at period end'}
              </p>
            </div>
            <div className="header-actions">
              {subscription.cancelAtPeriodEnd ? (
                <button
                  type="button"
                  className="btn btn-primary"
                  disabled={busyAction !== null}
                  onClick={() => void handleReactivate()}
                >
                  {busyAction === 'reactivate' ? 'Reactivating...' : 'Reactivate Subscription'}
                </button>
              ) : (
                subscription.plan !== 'FREE' &&
                subscription.status !== 'CANCELED' && (
                  <>
                    <button
                      type="button"
                      className="btn btn-secondary"
                      disabled={busyAction !== null}
                      onClick={() => void handleCancel(false)}
                    >
                      Cancel at Period End
                    </button>
                    <button
                      type="button"
                      className="btn btn-danger-outline"
                      disabled={busyAction !== null}
                      onClick={() => void handleCancel(true)}
                    >
                      Cancel Immediately
                    </button>
                  </>
                )
              )}
            </div>
          </div>

          <dl className="detail-list">
            <div>
              <dt>Seat Limit</dt>
              <dd>{subscription.maxSeats > 100000 ? 'Unlimited' : subscription.maxSeats}</dd>
            </div>
            <div>
              <dt>Project Limit</dt>
              <dd>{subscription.maxProjects > 100000 ? 'Unlimited' : subscription.maxProjects}</dd>
            </div>
            <div>
              <dt>Monthly API Limit</dt>
              <dd>{subscription.monthlyApiRequestLimit.toLocaleString()}</dd>
            </div>
            <div>
              <dt>Renewal Date</dt>
              <dd>{formatDate(subscription.renewalDate)}</dd>
            </div>
            {subscription.trialEndAt && (
              <div>
                <dt>Trial Ends</dt>
                <dd>{formatDate(subscription.trialEndAt)}</dd>
              </div>
            )}
          </dl>
        </section>
      )}

      <section>
        <h2 style={{ marginBottom: 12 }}>Available Plans</h2>
        <div className="plans-grid">
          {plans.map((plan) => {
            const isCurrent =
              subscription?.plan === plan.plan &&
              (subscription.status === 'ACTIVE' || subscription.status === 'TRIALING')
            return (
              <article
                key={plan.plan}
                className={`card plan-card ${isCurrent ? 'plan-card-current' : ''}`}
              >
                <div>
                  <div className="modal-header" style={{ marginBottom: 6 }}>
                    <h3>{plan.displayName}</h3>
                    {isCurrent && <span className="badge badge-status-active">Current</span>}
                  </div>
                  <div className="plan-price">
                    {plan.monthlyPriceInr === 0 ? 'Free' : `₹${plan.monthlyPriceInr}/mo`}
                  </div>
                  <p className="card-desc" style={{ marginTop: 6 }}>
                    {plan.description}
                  </p>
                  <ul className="plan-features">
                    {plan.features.map((feature) => (
                      <li key={feature}>{feature}</li>
                    ))}
                  </ul>
                </div>

                <div className="form-stack">
                  {plan.plan !== 'FREE' && (
                    <button
                      type="button"
                      className="btn btn-primary btn-full"
                      disabled={isCurrent || busyAction !== null}
                      onClick={() => void handleCheckout(plan.plan)}
                    >
                      {busyAction === `checkout-${plan.plan}`
                        ? 'Redirecting...'
                        : 'Stripe Checkout'}
                    </button>
                  )}
                  <button
                    type="button"
                    className="btn btn-secondary btn-full"
                    disabled={isCurrent || busyAction !== null}
                    onClick={() => void handleChangePlan(plan.plan)}
                  >
                    {busyAction === `switch-${plan.plan}`
                      ? 'Updating...'
                      : isCurrent
                        ? 'Active Plan'
                        : `Switch to ${plan.displayName}`}
                  </button>
                </div>
              </article>
            )
          })}
        </div>
      </section>

      <section>
        <h2 style={{ marginBottom: 12 }}>Billing History</h2>
        {!history || history.content.length === 0 ? (
          <div className="card empty-state">No billing events recorded yet.</div>
        ) : (
          <>
            <div className="table-wrapper">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Date</th>
                    <th>Event</th>
                    <th>Plan</th>
                    <th>Status</th>
                    <th>Amount</th>
                    <th>Description</th>
                  </tr>
                </thead>
                <tbody>
                  {history.content.map((item) => (
                    <tr key={item.id}>
                      <td>{formatDateTime(item.createdAt)}</td>
                      <td>{formatEnumLabel(item.eventType)}</td>
                      <td>
                        {item.previousPlan && item.previousPlan !== item.plan
                          ? `${item.previousPlan} → ${item.plan}`
                          : item.plan}
                      </td>
                      <td>
                        <span
                          className={`badge badge-status-${item.paymentStatus.toLowerCase()}`}
                        >
                          {item.paymentStatus}
                        </span>
                      </td>
                      <td>{formatMoney(item.amountMinorUnits, item.currency)}</td>
                      <td>
                        {item.description ?? '—'}
                        {item.hostedInvoiceUrl && (
                          <div>
                            <a
                              href={item.hostedInvoiceUrl}
                              target="_blank"
                              rel="noreferrer"
                              className="text-link"
                            >
                              Invoice
                            </a>
                          </div>
                        )}
                      </td>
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
              onPageChange={setHistoryPage}
            />
          </>
        )}
      </section>
    </div>
  )
}
