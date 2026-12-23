import { apiClient } from './client'
import type {
  AuthResponse,
  ForgotPasswordPayload,
  LoginPayload,
  MessageResponse,
  RegisterPayload,
  ResetPasswordPayload,
  UserProfileResponse,
} from '../types/auth'

export const authApi = {
  async register(payload: RegisterPayload): Promise<AuthResponse> {
    const { data } = await apiClient.post<AuthResponse>('/auth/register', payload)
    return data
  },

  async login(payload: LoginPayload): Promise<AuthResponse> {
    const { data } = await apiClient.post<AuthResponse>('/auth/login', payload)
    return data
  },

  async logout(refreshToken: string | null): Promise<MessageResponse> {
    const { data } = await apiClient.post<MessageResponse>(
      '/auth/logout',
      refreshToken ? { refreshToken } : {}
    )
    return data
  },

  async forgotPassword(payload: ForgotPasswordPayload): Promise<MessageResponse> {
    const { data } = await apiClient.post<MessageResponse>('/auth/forgot-password', payload)
    return data
  },

  async resetPassword(payload: ResetPasswordPayload): Promise<MessageResponse> {
    const { data } = await apiClient.post<MessageResponse>('/auth/reset-password', payload)
    return data
  },

  async getMe(): Promise<UserProfileResponse> {
    const { data } = await apiClient.get<UserProfileResponse>('/auth/me')
    return data
  },
}
