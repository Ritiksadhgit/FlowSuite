import { apiClient } from './client'
import type {
  HealthResponse,
  Organization,
  UpdateOrganizationPayload,
} from '../types/auth'

export const organizationApi = {
  async getCurrent(): Promise<Organization> {
    const { data } = await apiClient.get<Organization>('/organizations/current')
    return data
  },

  async updateCurrent(payload: UpdateOrganizationPayload): Promise<Organization> {
    const { data } = await apiClient.put<Organization>('/organizations/current', payload)
    return data
  },

  async getHealth(): Promise<HealthResponse> {
    const { data } = await apiClient.get<HealthResponse>('/health')
    return data
  },
}
