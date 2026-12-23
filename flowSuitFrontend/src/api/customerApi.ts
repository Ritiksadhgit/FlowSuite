import { apiClient } from './client'
import type {
  CreateCustomerPayload,
  Customer,
  CustomerStatus,
  PagedResponse,
  UpdateCustomerPayload,
} from '../types/workspace'

export const customerApi = {
  async list(params?: {
    status?: CustomerStatus | ''
    search?: string
    page?: number
    size?: number
    sort?: string
  }): Promise<PagedResponse<Customer>> {
    const query = {
      status: params?.status || undefined,
      search: params?.search?.trim() || undefined,
      page: params?.page ?? 0,
      size: params?.size ?? 10,
      sort: params?.sort ?? 'createdAt,desc',
    }
    const { data } = await apiClient.get<PagedResponse<Customer>>('/customers', { params: query })
    return data
  },

  async create(payload: CreateCustomerPayload): Promise<Customer> {
    const { data } = await apiClient.post<Customer>('/customers', payload)
    return data
  },

  async update(customerId: number, payload: UpdateCustomerPayload): Promise<Customer> {
    const { data } = await apiClient.put<Customer>(`/customers/${customerId}`, payload)
    return data
  },

  async remove(customerId: number): Promise<void> {
    await apiClient.delete(`/customers/${customerId}`)
  },
}
