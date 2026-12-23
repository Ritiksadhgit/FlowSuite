import { createContext } from 'react'
import type {
  AuthResponse,
  LoginPayload,
  Organization,
  RegisterPayload,
  Role,
  User,
} from '../types/auth'

export interface AuthContextValue {
  user: User | null
  organization: Organization | null
  isAuthenticated: boolean
  isInitializing: boolean
  login: (payload: LoginPayload) => Promise<AuthResponse>
  register: (payload: RegisterPayload) => Promise<AuthResponse>
  applySession: (response: AuthResponse) => AuthResponse
  logout: () => Promise<void>
  refreshProfile: () => Promise<void>
  setOrganization: (organization: Organization) => void
  hasRole: (...roles: Role[]) => boolean
}

export const AuthContext = createContext<AuthContextValue | null>(null)
