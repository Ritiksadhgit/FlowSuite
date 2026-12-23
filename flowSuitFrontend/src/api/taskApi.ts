import { apiClient } from './client'
import type {
  CreateTaskPayload,
  PagedResponse,
  Task,
  TaskPriority,
  TaskStatus,
  UpdateTaskPayload,
} from '../types/workspace'

export const taskApi = {
  async list(params?: {
    projectId?: number | ''
    status?: TaskStatus | ''
    priority?: TaskPriority | ''
    assigneeId?: number | ''
    search?: string
    page?: number
    size?: number
    sort?: string
  }): Promise<PagedResponse<Task>> {
    const query = {
      projectId: params?.projectId || undefined,
      status: params?.status || undefined,
      priority: params?.priority || undefined,
      assigneeId: params?.assigneeId || undefined,
      search: params?.search?.trim() || undefined,
      page: params?.page ?? 0,
      size: params?.size ?? 10,
      sort: params?.sort ?? 'createdAt,desc',
    }
    const { data } = await apiClient.get<PagedResponse<Task>>('/tasks', { params: query })
    return data
  },

  async create(payload: CreateTaskPayload): Promise<Task> {
    const { data } = await apiClient.post<Task>('/tasks', payload)
    return data
  },

  async update(taskId: number, payload: UpdateTaskPayload): Promise<Task> {
    const { data } = await apiClient.put<Task>(`/tasks/${taskId}`, payload)
    return data
  },

  async updateStatus(taskId: number, status: TaskStatus): Promise<Task> {
    const { data } = await apiClient.patch<Task>(`/tasks/${taskId}/status`, { status })
    return data
  },

  async remove(taskId: number): Promise<void> {
    await apiClient.delete(`/tasks/${taskId}`)
  },
}
