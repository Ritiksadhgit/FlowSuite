import type { Role, SubscriptionPlan } from './auth'

export interface PagedResponse<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  first: boolean
  last: boolean
}

export type ProjectStatus = 'ACTIVE' | 'ON_HOLD' | 'COMPLETED' | 'ARCHIVED'

export interface Project {
  id: number
  organizationId: number
  name: string
  code: string
  description: string | null
  status: ProjectStatus
  startDate: string | null
  dueDate: string | null
  createdById: number
  createdByName: string
  taskCount: number
  createdAt: string
  updatedAt: string
}

export interface CreateProjectPayload {
  name: string
  code: string
  description?: string
  status?: ProjectStatus
  startDate?: string
  dueDate?: string
}

export interface UpdateProjectPayload {
  name: string
  code: string
  description?: string
  status?: ProjectStatus
  startDate?: string
  dueDate?: string
}

export type TaskStatus = 'TODO' | 'IN_PROGRESS' | 'IN_REVIEW' | 'DONE'
export type TaskPriority = 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT'

export interface Task {
  id: number
  organizationId: number
  projectId: number
  projectName: string
  projectCode: string
  title: string
  description: string | null
  status: TaskStatus
  priority: TaskPriority
  assigneeId: number | null
  assigneeName: string | null
  createdById: number
  createdByName: string
  dueDate: string | null
  createdAt: string
  updatedAt: string
}

export interface CreateTaskPayload {
  projectId?: number
  title: string
  description?: string
  status?: TaskStatus
  priority?: TaskPriority
  assigneeId?: number | null
  dueDate?: string
}

export interface UpdateTaskPayload {
  title: string
  description?: string
  status?: TaskStatus
  priority?: TaskPriority
  assigneeId?: number | null
  dueDate?: string
}

export type CustomerStatus = 'ACTIVE' | 'INACTIVE' | 'PROSPECT'

export interface Customer {
  id: number
  organizationId: number
  name: string
  email: string
  phone: string | null
  company: string | null
  status: CustomerStatus
  notes: string | null
  createdById: number
  createdByName: string
  createdAt: string
  updatedAt: string
}

export interface CreateCustomerPayload {
  name: string
  email: string
  phone?: string
  company?: string
  status?: CustomerStatus
  notes?: string
}

export interface UpdateCustomerPayload {
  name: string
  email: string
  phone?: string
  company?: string
  status?: CustomerStatus
  notes?: string
}

export type InvitationStatus = 'PENDING' | 'ACCEPTED' | 'EXPIRED' | 'REVOKED'

export interface TeamInvitation {
  id: number
  organizationId: number
  email: string
  role: Role
  status: InvitationStatus
  invitedById: number
  invitedByName: string
  expiresAt: string
  acceptedAt: string | null
  createdAt: string
  inviteToken?: string
}

export interface InviteTeamMemberPayload {
  email: string
  role: Role
}

export interface AcceptInvitationPayload {
  token: string
  fullName: string
  password: string
}

export type SubscriptionStatus = 'ACTIVE' | 'TRIALING' | 'PAST_DUE' | 'CANCELED' | 'INCOMPLETE'
export type BillingEventType =
  | 'CHECKOUT_INITIATED'
  | 'CHECKOUT_COMPLETED'
  | 'TRIAL_STARTED'
  | 'PLAN_UPGRADED'
  | 'PLAN_DOWNGRADED'
  | 'PAYMENT_SUCCEEDED'
  | 'PAYMENT_FAILED'
  | 'SUBSCRIPTION_CANCELED'
  | 'SUBSCRIPTION_REACTIVATED'
export type PaymentStatus = 'PENDING' | 'SUCCEEDED' | 'FAILED' | 'CANCELED'

export interface PlanInfo {
  plan: SubscriptionPlan
  displayName: string
  description: string
  monthlyPriceInr: number
  monthlyPriceMinorUnits: number
  currency: string
  maxSeats: number
  maxProjects: number
  monthlyApiRequests: number
  trialDays: number
  features: string[]
}

export interface Subscription {
  id: number
  organizationId: number
  plan: SubscriptionPlan
  status: SubscriptionStatus
  stripeCustomerId: string | null
  stripeSubscriptionId: string | null
  trialStartAt: string | null
  trialEndAt: string | null
  currentPeriodStart: string | null
  currentPeriodEnd: string | null
  renewalDate: string | null
  canceledAt: string | null
  cancelAtPeriodEnd: boolean
  amountMinorUnits: number
  currency: string
  maxSeats: number
  maxProjects: number
  monthlyApiRequestLimit: number
  createdAt: string
  updatedAt: string
}

export interface CheckoutSessionResponse {
  sessionId: string
  checkoutUrl: string
  publishableKey: string
  plan: SubscriptionPlan
  amountMinorUnits: number
  currency: string
  paymentStatus: PaymentStatus
  trialDays: number
}

export interface BillingHistoryItem {
  id: number
  organizationId: number
  eventType: BillingEventType
  plan: SubscriptionPlan
  previousPlan: SubscriptionPlan | null
  paymentStatus: PaymentStatus
  amountMinorUnits: number
  currency: string
  stripeCheckoutSessionId: string | null
  stripeInvoiceId: string | null
  hostedInvoiceUrl: string | null
  description: string | null
  createdAt: string
}

export interface PaymentStatusResponse {
  organizationId: number
  plan: SubscriptionPlan
  subscriptionStatus: SubscriptionStatus
  paymentStatus: PaymentStatus
  stripeCheckoutSessionId: string | null
  amountMinorUnits: number
  currency: string
  verifiedWithStripe: boolean
  message: string
  checkedAt: string
}

export interface LimitUtilizationItem {
  used: number
  limit: number
  unlimited: boolean
  remaining: number | null
  utilizationPercent: number
}

export interface UsageDashboard {
  organizationId: number
  plan: SubscriptionPlan
  subscriptionStatus: SubscriptionStatus
  renewalDate: string | null
  trialEndAt: string | null
  totalMembers: number
  activeMembers: number
  inactiveMembers: number
  totalProjects: number
  activeProjects: number
  completedProjects: number
  totalTasks: number
  pendingTasks: number
  inProgressTasks: number
  completedTasks: number
  currentBillingMonth: string
  monthlyApiRequestsUsed: number
  seats: LimitUtilizationItem
  projects: LimitUtilizationItem
  apiRequests: LimitUtilizationItem
}

export interface CurrentUsage {
  organizationId: number
  usageYearMonth: string
  plan: SubscriptionPlan
  subscriptionStatus: SubscriptionStatus
  apiRequestsUsed: number
  apiRequestsLimit: number
  remainingApiRequests: number
  apiUtilizationPercent: number
  activeSeats: number
  maxSeats: number
  totalProjects: number
  maxProjects: number
  lastRequestAt: string | null
}

export interface MonthlyUsageItem {
  organizationId: number
  usageYearMonth: string
  requestCount: number
  limitCount: number
  utilizationPercent: number
  lastRequestAt: string | null
}

export interface PlanUtilization {
  organizationId: number
  plan: SubscriptionPlan
  subscriptionStatus: SubscriptionStatus
  seats: LimitUtilizationItem
  projects: LimitUtilizationItem
  apiRequests: LimitUtilizationItem
}

export type AuditAction =
  | 'USER_REGISTERED'
  | 'USER_LOGIN_SUCCESS'
  | 'USER_LOGIN_FAILED'
  | 'USER_LOGOUT'
  | 'PASSWORD_RESET_REQUESTED'
  | 'PASSWORD_RESET_COMPLETED'
  | 'ORGANIZATION_CREATED'
  | 'ORGANIZATION_UPDATED'
  | 'PROJECT_CREATED'
  | 'PROJECT_UPDATED'
  | 'PROJECT_STATUS_UPDATED'
  | 'PROJECT_DELETED'
  | 'TASK_CREATED'
  | 'TASK_UPDATED'
  | 'TASK_STATUS_UPDATED'
  | 'TASK_DELETED'
  | 'CUSTOMER_CREATED'
  | 'CUSTOMER_UPDATED'
  | 'CUSTOMER_DELETED'
  | 'TEAM_MEMBER_INVITED'
  | 'TEAM_INVITATION_REVOKED'
  | 'TEAM_INVITATION_ACCEPTED'
  | 'TEAM_MEMBER_ROLE_UPDATED'
  | 'TEAM_MEMBER_STATUS_UPDATED'
  | 'TEAM_MEMBER_DEACTIVATED'
  | 'BILLING_CHECKOUT_INITIATED'
  | 'SUBSCRIPTION_UPGRADED'
  | 'SUBSCRIPTION_DOWNGRADED'
  | 'SUBSCRIPTION_TRIAL_STARTED'
  | 'SUBSCRIPTION_CANCELED'
  | 'SUBSCRIPTION_REACTIVATED'
  | 'BILLING_CHECKOUT_COMPLETED'
  | 'BILLING_PAYMENT_SUCCEEDED'
  | 'BILLING_PAYMENT_FAILED'

export type AuditEntityType =
  | 'USER'
  | 'ORGANIZATION'
  | 'PROJECT'
  | 'TASK'
  | 'CUSTOMER'
  | 'TEAM_INVITATION'
  | 'SUBSCRIPTION'
  | 'BILLING'

export interface AuditLog {
  id: number
  organizationId: number
  userId: number | null
  actorEmail: string | null
  action: AuditAction
  entityType: AuditEntityType
  entityId: number | null
  summary: string
  ipAddress: string | null
  createdAt: string
}

export type NotificationType =
  | 'WELCOME'
  | 'PASSWORD_RESET_REQUESTED'
  | 'TEAM_INVITATION_CREATED'
  | 'TEAM_INVITATION_ACCEPTED'
  | 'TASK_ASSIGNED'
  | 'TASK_STATUS_UPDATED'
  | 'PROJECT_CREATED'
  | 'PROJECT_UPDATED'
  | 'SUBSCRIPTION_UPDATED'
  | 'SUBSCRIPTION_CANCELED'
  | 'PAYMENT_SUCCEEDED'
  | 'PAYMENT_FAILED'

export type NotificationStatus = 'UNREAD' | 'READ'

export interface NotificationItem {
  id: number
  organizationId: number
  recipientUserId: number
  title: string
  message: string
  type: NotificationType
  status: NotificationStatus
  read: boolean
  relatedEntityType: AuditEntityType | null
  relatedEntityId: number | null
  readAt: string | null
  createdAt: string
}

export interface UnreadCountResponse {
  unreadCount: number
}

export interface MarkAllReadResponse {
  updatedCount: number
}

export interface NotificationPreference {
  organizationId: number
  userId: number
  inAppEnabled: boolean
  emailEnabled: boolean
  teamNotificationsEnabled: boolean
  projectNotificationsEnabled: boolean
  taskNotificationsEnabled: boolean
  billingNotificationsEnabled: boolean
  updatedAt: string
}

export interface UpdateNotificationPreferencesPayload {
  inAppEnabled?: boolean
  emailEnabled?: boolean
  teamNotificationsEnabled?: boolean
  projectNotificationsEnabled?: boolean
  taskNotificationsEnabled?: boolean
  billingNotificationsEnabled?: boolean
}
