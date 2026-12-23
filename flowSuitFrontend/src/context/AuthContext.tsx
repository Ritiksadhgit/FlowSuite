import { useCallback, useEffect, useState, type ReactNode } from 'react'
import { authApi } from '../api/authApi'
import { setOnSessionExpired, tokenStorage } from '../api/client'
import type {
  AuthResponse,
  LoginPayload,
  Organization,
  RegisterPayload,
  Role,
  User,
} from '../types/auth'
import { AuthContext } from './authContextStore'

interface AuthProviderProps {
  children: ReactNode
}

export function AuthProvider({ children }: AuthProviderProps) {
  const [user, setUser] = useState<User | null>(null)
  const [organization, setOrganizationState] = useState<Organization | null>(null)
  const [isInitializing, setIsInitializing] = useState<boolean>(() =>
    Boolean(tokenStorage.getAccessToken() || tokenStorage.getRefreshToken())
  )

  const clearSession = useCallback(() => {
    tokenStorage.clear()
    setUser(null)
    setOrganizationState(null)
  }, [])

  const applyAuthResponse = useCallback((response: AuthResponse): AuthResponse => {
    tokenStorage.setTokens(response.accessToken, response.refreshToken)
    setUser(response.user)
    setOrganizationState(response.organization)
    return response
  }, [])

  const refreshProfile = useCallback(async () => {
    const profile = await authApi.getMe()
    setUser(profile.user)
    setOrganizationState(profile.organization)
  }, [])

  useEffect(() => {
    setOnSessionExpired(clearSession)
    return () => setOnSessionExpired(null)
  }, [clearSession])

  useEffect(() => {
    let cancelled = false
    const hasToken = Boolean(
      tokenStorage.getAccessToken() || tokenStorage.getRefreshToken()
    )
    if (!hasToken) {
      return
    }

    authApi
      .getMe()
      .then((profile) => {
        if (!cancelled) {
          setUser(profile.user)
          setOrganizationState(profile.organization)
        }
      })
      .catch(() => {
        if (!cancelled) {
          clearSession()
        }
      })
      .finally(() => {
        if (!cancelled) {
          setIsInitializing(false)
        }
      })

    return () => {
      cancelled = true
    }
  }, [clearSession])

  const login = useCallback(
    async (payload: LoginPayload) => {
      const response = await authApi.login(payload)
      return applyAuthResponse(response)
    },
    [applyAuthResponse]
  )

  const register = useCallback(
    async (payload: RegisterPayload) => {
      const response = await authApi.register(payload)
      return applyAuthResponse(response)
    },
    [applyAuthResponse]
  )

  const logout = useCallback(async () => {
    const refreshToken = tokenStorage.getRefreshToken()
    try {
      if (tokenStorage.getAccessToken()) {
        await authApi.logout(refreshToken)
      }
    } catch {
      // Clear local session regardless of server revocation errors
    } finally {
      clearSession()
    }
  }, [clearSession])

  const setOrganization = useCallback((updatedOrg: Organization) => {
    setOrganizationState(updatedOrg)
  }, [])

  const hasRole = useCallback(
    (...roles: Role[]) => {
      if (!user) return false
      return roles.includes(user.role)
    },
    [user]
  )

  return (
    <AuthContext.Provider
      value={{
        user,
        organization,
        isAuthenticated: Boolean(user && organization),
        isInitializing,
        login,
        register,
        applySession: applyAuthResponse,
        logout,
        refreshProfile,
        setOrganization,
        hasRole,
      }}
    >
      {children}
    </AuthContext.Provider>
  )
}
