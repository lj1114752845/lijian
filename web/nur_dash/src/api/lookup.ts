import { request } from './http'

export interface MetadataLookup {
  id: number
  category: string
  code: string
  name: string
  unit?: string | null
  sortOrder: number
  reserved1?: string | null
  reserved2?: string | null
}

/** 登录即可：启用元数据；可按 category 过滤 */
export function listMetadataLookups(category?: string): Promise<MetadataLookup[]> {
  const q = category ? `?category=${encodeURIComponent(category)}` : ''
  return request<MetadataLookup[]>(`/lookups/metadata${q}`)
}
