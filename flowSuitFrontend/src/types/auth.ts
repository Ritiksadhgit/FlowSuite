export type Role = 'OWNER' | 'ADMIN' | 'MANAGER' | 'MEMBER'

export type SubscriptionPlan = 'FREE' | 'STARTER' | 'PROFESSIONAL' | 'ENTERPRISE'

export interface User {
  id: number
  fullName: string
  email: string
  role: Role
  organizationId: number
  active: boolean
  createdAt: string
}

export interface Organization {
  id: number
  name: string
  slug: string
  plan: SubscriptionPlan
  active: boolean
  createdAt: string
}

export interface AuthResponse {
  accessToken: string
  refreshToken: string
  tokenType: string
  expiresInSeconds: number
  user: User
  organization: Organization
}

export interface UserProfileResponse {
  user: User
  organization: Organization
}

export interface MessageResponse {
  message: string
  resetToken?: string
}

export interface LoginPayload {
  email: string
  password: string
}

export interface RegisterPayload {
  fullName: string
  email: string
  password: string
  organizationName: string
}

export interface ForgotPasswordPayload {
  email: string
}

export interface ResetPasswordPayload {
  token: string
  newPassword: string
}

export interface UpdateOrganizationPayload {
  name: string
}

export interface HealthResponse {
  status: string
  service: string
}

export interface ApiErrorResponse {
  timestamp?: string
  status: number
  error?: string
  title?: string
  message?: string
  detail?: string
  path?: string
  validationErrors?: Record<string, string>
}
