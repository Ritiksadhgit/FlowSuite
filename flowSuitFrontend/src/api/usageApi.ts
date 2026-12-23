import { apiClient } from './client'
import type {
  CurrentUsage,
  MonthlyUsageItem,
  PagedResponse,
  PlanUtilization,
  UsageDashboard,
} from '../types/workspace'

export const usageApi = {
  async getDashboard(): Promise<UsageDashboard> {
    const { data } = await apiClient.get<UsageDashboard>('/usage/dashboard')
    return data
  },

  async getCurrent(): Promise<CurrentUsage> {
    const { data } = await apiClient.get<CurrentUsage>('/usage/current')
    return data
  },

  async getLimits(): Promise<PlanUtilization> {
    const { data } = await apiClient.get<PlanUtilization>('/usage/limits')
    return data
  },

  async getHistory(page = 0, size = 12): Promise<PagedResponse<MonthlyUsageItem>> {
    const { data } = await apiClient.get<PagedResponse<MonthlyUsageItem>>('/usage/history', {
      params: { page, size },
    })
    return data
  },
}
