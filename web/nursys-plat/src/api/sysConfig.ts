import { request } from './http'
import { appendPageParams, type PageResult } from './paging'

export type { PageResult } from './paging'

export interface SysConfigRow {
  id: number
  enabled: number
  cfgGroup: string
  cfgKey: string
  cfgValue: string | null
  name: string
  remark: string | null
  sortNo: number
  createTime: string | null
  createName: string | null
  updateTime: string | null
  updateName: string | null
  deletable: boolean
}

export interface CreateSysConfigPayload {
  cfgGroup: string
  cfgKey: string
  cfgValue?: string | null
  enabled?: number
  name: string
  remark?: string | null
  sortNo?: number
}

export interface UpdateSysConfigPayload {
  cfgValue?: string | null
  enabled?: number
  name: string
  remark?: string | null
  sortNo?: number
}

export function listSysConfig(params?: {
  group?: string | null
  page?: number
  pageSize?: number
}): Promise<PageResult<SysConfigRow>> {
  const q = new URLSearchParams()
  if (params?.group) q.set('group', params.group)
  appendPageParams(q, params)
  const qs = q.toString()
  return request<PageResult<SysConfigRow>>(`/sys-config${qs ? `?${qs}` : ''}`)
}

export function listSysConfigGroups(): Promise<string[]> {
  return request<string[]>('/sys-config/groups')
}

export function createSysConfig(payload: CreateSysConfigPayload): Promise<null> {
  return request<null>('/sys-config', { method: 'POST', body: JSON.stringify(payload) })
}

export function updateSysConfig(id: number, payload: UpdateSysConfigPayload): Promise<null> {
  return request<null>(`/sys-config/${id}`, { method: 'PUT', body: JSON.stringify(payload) })
}

export function deleteSysConfig(id: number): Promise<null> {
  return request<null>(`/sys-config/${id}`, { method: 'DELETE' })
}
