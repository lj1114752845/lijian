import { request } from './http'
import { appendPageParams, type PageResult } from './paging'

export type { PageResult } from './paging'

export interface MetadataRow {
  id: number
  enabled: number
  category: string
  code: string
  name: string
  unit: string | null
  sortOrder: number
  reserved1: string | null
  reserved2: string | null
  remark: string | null
  createTime: string | null
  createName: string | null
  updateTime: string | null
  updateName: string | null
}

export interface MetadataPayload {
  enabled: number
  category: string
  code: string
  name: string
  unit?: string | null
  sortOrder: number
  reserved1?: string | null
  reserved2?: string | null
  remark?: string | null
}

export function listMetadata(params?: {
  page?: number
  pageSize?: number
  category?: string | null
}): Promise<PageResult<MetadataRow>> {
  const q = new URLSearchParams()
  appendPageParams(q, params)
  const category = params?.category?.trim()
  if (category) q.set('category', category)
  const qs = q.toString()
  return request<PageResult<MetadataRow>>(`/metadata${qs ? `?${qs}` : ''}`)
}

/** 库中已有 + 系统已知类别码，去重排序。 */
export function listMetadataCategories(): Promise<string[]> {
  return request<string[]>('/metadata/categories')
}

export function createMetadata(payload: MetadataPayload): Promise<number> {
  return request<number>('/metadata', { method: 'POST', body: JSON.stringify(payload) })
}

export function updateMetadata(id: number, payload: MetadataPayload): Promise<null> {
  return request<null>(`/metadata/${id}`, { method: 'PUT', body: JSON.stringify(payload) })
}

export function updateMetadataStatus(id: number, enabled: number): Promise<null> {
  return request<null>(`/metadata/${id}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ enabled }),
  })
}

export function deleteMetadata(id: number): Promise<null> {
  return request<null>(`/metadata/${id}`, { method: 'DELETE' })
}
