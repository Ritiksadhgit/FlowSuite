import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { billingApi } from '../api/billingApi'
import { parseApiError } from '../api/client'
import { Alert } from '../components/Alert'
import { Spinner } from '../components/Spinner'
import { useAuth } from '../hooks/useAuth'
import type { PaymentStatusResponse } from '../types/workspace'
import { formatMoney } from '../utils/formatters'

interface BillingResultPageProps {
  mode: 'success' | 'cancel'
}

export function BillingResultPage({ mode }: BillingResultPageProps) {
  const [searchParams] = useSearchParams()
  const sessionId = searchParams.get('session_id') ?? undefined
  const { refreshProfile } = useAuth()

  const [statusData, setStatusData] = useState<PaymentStatusResponse | null>(null)
  const [loading, setLoading] = useState(mode === 'success')
  const [errorMessage, setErrorMessage] = useState<string | null>(null)

  useEffect(() => {
    if (mode === 'cancel') return

    let cancelled = false
    async function verifyPayment() {
      setLoading(true)
      try {
        const result = await billingApi.getPaymentStatus(sessionId)
        await refreshProfile()
        if (!cancelled) {
          setStatusData(result)
        }
      } catch (error) {
        if (!cancelled) {
          setErrorMessage(parseApiError(error, 'Failed to verify Stripe checkout status.').message)
        }
      } finally {
        if (!cancelled) {
          setLoading(false)
        }
      }
    }

    void verifyPayment()
    return () => {
      cancelled = true
    }
  }, [mode, sessionId, refreshProfile])

  if (loading) {
    return <Spinner label="Verifying checkout status with backend..." />
  }

  return (
    <div className="page-container">
      <div className="page-header">
        <div>
          <h1>{mode === 'success' ? 'Checkout Status' : 'Checkout Canceled'}</h1>
          <p className="page-subtitle">
            {mode === 'success'
              ? 'Subscription entitlement updates strictly after verified Stripe webhook confirmation.'
              : 'Your Stripe checkout session was canceled. No changes were applied.'}
          </p>
        </div>
        <Link to="/billing" className="btn btn-primary">
          Back to Billing
        </Link>
      </div>

      {mode === 'cancel' && (
        <Alert variant="warning" title="Payment not completed">
          You canceled checkout before completing payment. You can retry anytime from the Billing
          page.
        </Alert>
      )}

      {errorMessage && <Alert variant="error">{errorMessage}</Alert>}

      {statusData && (
        <section className="card">
          <h2>Backend Verification Result</h2>
          <p className="card-desc">{statusData.message}</p>
          <dl className="detail-list">
            <div>
              <dt>Plan</dt>
              <dd>{statusData.plan}</dd>
            </div>
            <div>
              <dt>Subscription Status</dt>
              <dd>{statusData.subscriptionStatus}</dd>
            </div>
            <div>
              <dt>Payment Status</dt>
              <dd>{statusData.paymentStatus}</dd>
            </div>
            <div>
              <dt>Verified With Stripe</dt>
              <dd>{statusData.verifiedWithStripe ? 'Yes' : 'Pending webhook'}</dd>
            </div>
            <div>
              <dt>Amount</dt>
              <dd>{formatMoney(statusData.amountMinorUnits, statusData.currency)}</dd>
            </div>
          </dl>
        </section>
      )}
    </div>
  )
}
