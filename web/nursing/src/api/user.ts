import { request } from './http'
import { appendPageParams, type PageResult } from './paging'

export type { PageResult } from './paging'

export type AccountRealm = 'CLINICAL' | 'QC' | 'PLAT'

export interface UserRow {
  id: number
  empNo: string
  name: string
  status: number
  reserved: boolean
  accountRealm: AccountRealm | string
  defaultDeptId: number | null
  defaultDeptName: string | null
  scopeDeptIds?: number[]
  scopeDeptNames?: string[]
  lastLoginTime: string | null
  roles: string[]
  source?: string
  createTime: string | null
  createName: string | null
  updateTime: string | null
  updateName: string | null
}

export interface CreateUserPayload {
  empNo: string
  name: string
  accountRealm: AccountRealm
  defaultDeptId?: number | null
  roleIds: number[]
}

export function listUsers(params: {
  accountRealm: AccountRealm
  page?: number
  pageSize?: number
  deptId?: number | null
  wardId?: number | null
  noWardScope?: boolean
  name?: string | null
  roleId?: number | null
}): Promise<PageResult<UserRow>> {
  const q = new URLSearchParams()
  q.set('accountRealm', params.accountRealm)
  appendPageParams(q, params)
  if (params.noWardScope) {
    q.set('noWardScope', 'true')
  } else {
    if (params.deptId != null) q.set('deptId', String(params.deptId))
    if (params.wardId != null) q.set('wardId', String(params.wardId))
  }
  const name = params.name?.trim()
  if (name) q.set('name', name)
  if (params.roleId != null) q.set('roleId', String(params.roleId))
  return request<PageResult<UserRow>>(`/users?${q.toString()}`)
}

export function createUser(payload: CreateUserPayload): Promise<number> {
  return request<number>('/users', { method: 'POST', body: JSON.stringify(payload) })
}

export function updateUserStatus(id: number, status: number): Promise<null> {
  return request<null>(`/users/${id}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ status }),
  })
}

export function updateUserRoles(id: number, roleIds: number[]): Promise<null> {
  return request<null>(`/users/${id}/roles`, {
    method: 'PUT',
    body: JSON.stringify({ roleIds }),
  })
}

export interface UpdateUserProfilePayload {
  name: string
  defaultDeptId?: number | null
  scopeDeptIds: number[]
}

export function updateUserProfile(id: number, payload: UpdateUserProfilePayload): Promise<UserRow> {
  return request<UserRow>(`/users/${id}/profile`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  })
}

export function resetUserPassword(id: number): Promise<null> {
  return request<null>(`/users/${id}/password`, { method: 'PUT' })
}
