import axios, { AxiosError, InternalAxiosRequestConfig } from 'axios'
import type { ApiErrorResponse, AuthResponse } from '../types/auth'

const ACCESS_TOKEN_KEY = 'flowsuite_access_token'
const REFRESH_TOKEN_KEY = 'flowsuite_refresh_token'

export const tokenStorage = {
  getAccessToken(): string | null {
    return localStorage.getItem(ACCESS_TOKEN_KEY)
  },
  getRefreshToken(): string | null {
    return localStorage.getItem(REFRESH_TOKEN_KEY)
  },
  setTokens(accessToken: string, refreshToken: string): void {
    localStorage.setItem(ACCESS_TOKEN_KEY, accessToken)
    localStorage.setItem(REFRESH_TOKEN_KEY, refreshToken)
  },
  clear(): void {
    localStorage.removeItem(ACCESS_TOKEN_KEY)
    localStorage.removeItem(REFRESH_TOKEN_KEY)
  },
}

function resolveApiBaseUrl(rawUrl?: string): string {
  const trimmed = rawUrl?.trim().replace(/\/+$/, '')
  if (!trimmed) {
    return '/api/v1'
  }
  return trimmed.endsWith('/api/v1') ? trimmed : `${trimmed}/api/v1`
}

const REQUEST_TIMEOUT_MS = 60000

const baseURL = resolveApiBaseUrl(import.meta.env.VITE_API_BASE_URL)

export const apiClient = axios.create({
  baseURL,
  headers: {
    'Content-Type': 'application/json',
  },
  timeout: REQUEST_TIMEOUT_MS,
})

interface RetryableRequestConfig extends InternalAxiosRequestConfig {
  _retry?: boolean
}

let isRefreshing = false
let pendingQueue: Array<{
  resolve: (token: string) => void
  reject: (error: unknown) => void
}> = []

function flushPendingQueue(error: unknown, token: string | null): void {
  pendingQueue.forEach(({ resolve, reject }) => {
    if (error || !token) {
      reject(error)
    } else {
      resolve(token)
    }
  })
  pendingQueue = []
}

let onSessionExpired: (() => void) | null = null

export function setOnSessionExpired(handler: (() => void) | null): void {
  onSessionExpired = handler
}

apiClient.interceptors.request.use((config) => {
  const token = tokenStorage.getAccessToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

const AUTH_SKIP_REFRESH_PATHS = [
  '/auth/login',
  '/auth/register',
  '/auth/refresh',
  '/auth/forgot-password',
  '/auth/reset-password',
  '/team/invitations/accept',
]

apiClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError<ApiErrorResponse>) => {
    const originalRequest = error.config as RetryableRequestConfig | undefined
    const status = error.response?.status
    const requestUrl = originalRequest?.url || ''

    const shouldSkipRefresh = AUTH_SKIP_REFRESH_PATHS.some((path) =>
      requestUrl.includes(path)
    )

    if (status === 401 && originalRequest && !originalRequest._retry && !shouldSkipRefresh) {
      const refreshToken = tokenStorage.getRefreshToken()
      if (!refreshToken) {
        tokenStorage.clear()
        onSessionExpired?.()
        return Promise.reject(error)
      }

      if (isRefreshing) {
        return new Promise<string>((resolve, reject) => {
          pendingQueue.push({ resolve, reject })
        }).then((newToken) => {
          originalRequest.headers.Authorization = `Bearer ${newToken}`
          return apiClient(originalRequest)
        })
      }

      originalRequest._retry = true
      isRefreshing = true

      try {
        const { data } = await axios.post<AuthResponse>(
          `${baseURL}/auth/refresh`,
          { refreshToken },
          { timeout: REQUEST_TIMEOUT_MS }
        )
        tokenStorage.setTokens(data.accessToken, data.refreshToken)
        flushPendingQueue(null, data.accessToken)
        originalRequest.headers.Authorization = `Bearer ${data.accessToken}`
        return apiClient(originalRequest)
      } catch (refreshError) {
        flushPendingQueue(refreshError, null)
        tokenStorage.clear()
        onSessionExpired?.()
        return Promise.reject(refreshError)
      } finally {
        isRefreshing = false
      }
    }

    return Promise.reject(error)
  }
)

export interface ParsedApiError {
  message: string
  fieldErrors: Record<string, string>
  status?: number
}

export function parseApiError(error: unknown, fallback = 'Something went wrong. Please try again.'): ParsedApiError {
  if (axios.isAxiosError<ApiErrorResponse>(error)) {
    const data = error.response?.data
    if (data && typeof data === 'object') {
      const resolvedMessage = data.message || data.detail || data.title || fallback
      return {
        message: resolvedMessage,
        fieldErrors: data.validationErrors ?? {},
        status: data.status ?? error.response?.status,
      }
    }
    if (error.code === 'ECONNABORTED') {
      return {
        message:
          'The FlowSuite backend took too long to respond (it may be waking up). Please wait a few seconds and try again.',
        fieldErrors: {},
      }
    }
    if (error.code === 'ERR_NETWORK') {
      return {
        message:
          'Unable to reach the FlowSuite backend server. Please verify the API server is reachable and CORS settings allow this origin.',
        fieldErrors: {},
      }
    }
  }
  return { message: fallback, fieldErrors: {} }
}
