import { apiClient } from './client'
import type {
  MarkAllReadResponse,
  NotificationItem,
  NotificationPreference,
  NotificationStatus,
  NotificationType,
  PagedResponse,
  UnreadCountResponse,
  UpdateNotificationPreferencesPayload,
} from '../types/workspace'

export function emitNotificationsChanged(): void {
  window.dispatchEvent(new Event('flowsuite:notifications-changed'))
}

export const notificationApi = {
  async list(params?: {
    status?: NotificationStatus | ''
    type?: NotificationType | ''
    page?: number
    size?: number
  }): Promise<PagedResponse<NotificationItem>> {
    const query = {
      status: params?.status || undefined,
      type: params?.type || undefined,
      page: params?.page ?? 0,
      size: params?.size ?? 15,
      sort: 'createdAt,desc',
    }
    const { data } = await apiClient.get<PagedResponse<NotificationItem>>('/notifications', {
      params: query,
    })
    return data
  },

  async getUnreadCount(): Promise<UnreadCountResponse> {
    const { data } = await apiClient.get<UnreadCountResponse>('/notifications/unread-count')
    return data
  },

  async markAsRead(notificationId: number): Promise<NotificationItem> {
    const { data } = await apiClient.patch<NotificationItem>(
      `/notifications/${notificationId}/read`
    )
    emitNotificationsChanged()
    return data
  },

  async markAllAsRead(): Promise<MarkAllReadResponse> {
    const { data } = await apiClient.patch<MarkAllReadResponse>('/notifications/read-all')
    emitNotificationsChanged()
    return data
  },

  async remove(notificationId: number): Promise<void> {
    await apiClient.delete(`/notifications/${notificationId}`)
    emitNotificationsChanged()
  },

  async getPreferences(): Promise<NotificationPreference> {
    const { data } = await apiClient.get<NotificationPreference>('/notifications/preferences')
    return data
  },

  async updatePreferences(
    payload: UpdateNotificationPreferencesPayload
  ): Promise<NotificationPreference> {
    const { data } = await apiClient.put<NotificationPreference>(
      '/notifications/preferences',
      payload
    )
    return data
  },
}
