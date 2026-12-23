import { apiClient } from './client'
import type { AuditAction, AuditEntityType, AuditLog, PagedResponse } from '../types/workspace'

export const auditApi = {
  async list(params?: {
    action?: AuditAction | ''
    entityType?: AuditEntityType | ''
    userId?: number | ''
    from?: string
    to?: string
    page?: number
    size?: number
  }): Promise<PagedResponse<AuditLog>> {
    const query = {
      action: params?.action || undefined,
      entityType: params?.entityType || undefined,
      userId: params?.userId || undefined,
      from: params?.from || undefined,
      to: params?.to || undefined,
      page: params?.page ?? 0,
      size: params?.size ?? 15,
      sort: 'createdAt,desc',
    }
    const { data } = await apiClient.get<PagedResponse<AuditLog>>('/audit-logs', { params: query })
    return data
  },
}
