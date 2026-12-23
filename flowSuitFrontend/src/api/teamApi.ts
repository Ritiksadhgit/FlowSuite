import { apiClient } from './client'
import type { AuthResponse, Role, User } from '../types/auth'
import type {
  AcceptInvitationPayload,
  InvitationStatus,
  InviteTeamMemberPayload,
  PagedResponse,
  TeamInvitation,
} from '../types/workspace'

export const teamApi = {
  async listMembers(params?: {
    role?: Role | ''
    active?: boolean | ''
    search?: string
    page?: number
    size?: number
  }): Promise<PagedResponse<User>> {
    const query = {
      role: params?.role || undefined,
      active: params?.active === '' ? undefined : params?.active,
      search: params?.search?.trim() || undefined,
      page: params?.page ?? 0,
      size: params?.size ?? 10,
    }
    const { data } = await apiClient.get<PagedResponse<User>>('/team/members', { params: query })
    return data
  },

  async updateMemberRole(memberId: number, role: Role): Promise<User> {
    const { data } = await apiClient.patch<User>(`/team/members/${memberId}/role`, { role })
    return data
  },

  async updateMemberStatus(memberId: number, active: boolean): Promise<User> {
    const { data } = await apiClient.patch<User>(`/team/members/${memberId}/status`, { active })
    return data
  },

  async invite(payload: InviteTeamMemberPayload): Promise<TeamInvitation> {
    const { data } = await apiClient.post<TeamInvitation>('/team/invitations', payload)
    return data
  },

  async listInvitations(params?: {
    status?: InvitationStatus | ''
    page?: number
    size?: number
  }): Promise<PagedResponse<TeamInvitation>> {
    const query = {
      status: params?.status || undefined,
      page: params?.page ?? 0,
      size: params?.size ?? 10,
    }
    const { data } = await apiClient.get<PagedResponse<TeamInvitation>>('/team/invitations', {
      params: query,
    })
    return data
  },

  async revokeInvitation(invitationId: number): Promise<void> {
    await apiClient.delete(`/team/invitations/${invitationId}`)
  },

  async acceptInvitation(payload: AcceptInvitationPayload): Promise<AuthResponse> {
    const { data } = await apiClient.post<AuthResponse>('/team/invitations/accept', payload)
    return data
  },
}
