import { request } from './http'

export interface DeptRow {
  id: number
  code: string
  hisCode: string | null
  name: string
  type: string
  parentId: number | null
  enabled: number
  sortOrder: number
  remark: string | null
  userCount: number
  /** LOCAL 手工 / HIS 同步 */
  source?: string
  createTime: string | null
  createName: string | null
  updateTime: string | null
  updateName: string | null
}

export interface CreateDeptPayload {
  code: string
  hisCode?: string | null
  name: string
  type: string
  parentId?: number | null
  sortOrder: number
  remark?: string | null
}

export interface UpdateDeptPayload {
  hisCode?: string | null
  name: string
  parentId?: number | null
  sortOrder: number
  remark?: string | null
}

export function listDepts(): Promise<DeptRow[]> {
  return request<DeptRow[]>('/depts')
}

export function createDept(payload: CreateDeptPayload): Promise<number> {
  return request<number>('/depts', { method: 'POST', body: JSON.stringify(payload) })
}

export function updateDept(id: number, payload: UpdateDeptPayload): Promise<null> {
  return request<null>(`/depts/${id}`, { method: 'PUT', body: JSON.stringify(payload) })
}

export function updateDeptStatus(id: number, enabled: number): Promise<null> {
  return request<null>(`/depts/${id}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ enabled }),
  })
}

export function deleteDept(id: number): Promise<null> {
  return request<null>(`/depts/${id}`, { method: 'DELETE' })
}
