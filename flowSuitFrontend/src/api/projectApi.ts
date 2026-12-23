import { apiClient } from './client'
import type {
  CreateProjectPayload,
  PagedResponse,
  Project,
  ProjectStatus,
  UpdateProjectPayload,
} from '../types/workspace'

export const projectApi = {
  async list(params?: {
    status?: ProjectStatus | ''
    search?: string
    page?: number
    size?: number
    sort?: string
  }): Promise<PagedResponse<Project>> {
    const query = {
      status: params?.status || undefined,
      search: params?.search?.trim() || undefined,
      page: params?.page ?? 0,
      size: params?.size ?? 10,
      sort: params?.sort ?? 'createdAt,desc',
    }
    const { data } = await apiClient.get<PagedResponse<Project>>('/projects', { params: query })
    return data
  },

  async create(payload: CreateProjectPayload): Promise<Project> {
    const { data } = await apiClient.post<Project>('/projects', payload)
    return data
  },

  async update(projectId: number, payload: UpdateProjectPayload): Promise<Project> {
    const { data } = await apiClient.put<Project>(`/projects/${projectId}`, payload)
    return data
  },

  async updateStatus(projectId: number, status: ProjectStatus): Promise<Project> {
    const { data } = await apiClient.patch<Project>(`/projects/${projectId}/status`, { status })
    return data
  },

  async remove(projectId: number): Promise<void> {
    await apiClient.delete(`/projects/${projectId}`)
  },
}
