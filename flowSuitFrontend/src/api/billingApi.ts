import { apiClient } from './client'
import type { SubscriptionPlan } from '../types/auth'
import type {
  BillingHistoryItem,
  CheckoutSessionResponse,
  PagedResponse,
  PaymentStatusResponse,
  PlanInfo,
  Subscription,
} from '../types/workspace'

export const billingApi = {
  async getPlans(): Promise<PlanInfo[]> {
    const { data } = await apiClient.get<PlanInfo[]>('/billing/plans')
    return data
  },

  async getSubscription(): Promise<Subscription> {
    const { data } = await apiClient.get<Subscription>('/billing/subscription')
    return data
  },

  async createCheckoutSession(payload: {
    plan: SubscriptionPlan
    startTrial: boolean
    successUrl: string
    cancelUrl: string
  }): Promise<CheckoutSessionResponse> {
    const { data } = await apiClient.post<CheckoutSessionResponse>(
      '/billing/checkout-session',
      payload
    )
    return data
  },

  async changePlan(targetPlan: SubscriptionPlan, startTrial = false): Promise<Subscription> {
    const { data } = await apiClient.post<Subscription>('/billing/subscription/change-plan', {
      targetPlan,
      startTrial,
    })
    return data
  },

  async cancelSubscription(immediate = false): Promise<Subscription> {
    const { data } = await apiClient.post<Subscription>('/billing/subscription/cancel', {
      immediate,
    })
    return data
  },

  async reactivateSubscription(): Promise<Subscription> {
    const { data } = await apiClient.post<Subscription>('/billing/subscription/reactivate')
    return data
  },

  async getHistory(page = 0, size = 10): Promise<PagedResponse<BillingHistoryItem>> {
    const { data } = await apiClient.get<PagedResponse<BillingHistoryItem>>('/billing/history', {
      params: { page, size },
    })
    return data
  },

  async getPaymentStatus(sessionId?: string): Promise<PaymentStatusResponse> {
    const { data } = await apiClient.get<PaymentStatusResponse>('/billing/payment-status', {
      params: sessionId ? { sessionId } : undefined,
    })
    return data
  },
}
