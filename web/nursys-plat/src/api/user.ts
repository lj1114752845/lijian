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
  /** LOCAL 手工 / HIS 同步 */
  source?: string
  createTime: string | null
  createName: string | null
  updateTime: string | null
  updateName: string | null
}

export interface RoleVo {
  id: number
  code: string
  name: string
  domain: AccountRealm | string
  enabled: number
  reserved: boolean
  sortOrder: number
  remark: string | null
  userCount: number
  permissionIds: number[]
  permissionCodes: string[]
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
  /** 仅无病区范围关联的账号 */
  noWardScope?: boolean
  name?: string | null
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

/** 管理员将指定账号密码重置为工号@0315 */
export function resetUserPassword(id: number): Promise<null> {
  return request<null>(`/users/${id}/password`, { method: 'PUT' })
}

export function listRoles(domain?: AccountRealm): Promise<RoleVo[]> {
  const q = domain ? `?domain=${encodeURIComponent(domain)}` : ''
  return request<RoleVo[]>(`/roles${q}`)
}

/* ---------- 角色维护 ---------- */

export interface CreateRolePayload {
  code: string
  name: string
  domain: AccountRealm
  sortOrder: number
  remark?: string | null
}

export interface UpdateRolePayload {
  name: string
  sortOrder: number
  remark?: string | null
}

export function createRole(payload: CreateRolePayload): Promise<number> {
  return request<number>('/roles', { method: 'POST', body: JSON.stringify(payload) })
}

export function updateRole(id: number, payload: UpdateRolePayload): Promise<null> {
  return request<null>(`/roles/${id}`, { method: 'PUT', body: JSON.stringify(payload) })
}

export function updateRoleStatus(id: number, enabled: number): Promise<null> {
  return request<null>(`/roles/${id}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ enabled }),
  })
}

export function updateRolePermissions(id: number, permissionIds: number[]): Promise<null> {
  return request<null>(`/roles/${id}/permissions`, {
    method: 'PUT',
    body: JSON.stringify({ permissionIds }),
  })
}

export function deleteRole(id: number): Promise<null> {
  return request<null>(`/roles/${id}`, { method: 'DELETE' })
}

/* ---------- 权限维护 ---------- */

/** 与后端 lmn_sys_permission.domain 一致 */
export type PermissionDomain = 'CLINICAL' | 'QC' | 'PLAT'

export interface PermissionRow {
  id: number
  code: string
  name: string
  domain: PermissionDomain
  type: number
  parentId: number | null
  path: string | null
  icon: string | null
  sortOrder: number
  enabled: number
  createTime: string | null
  createName: string | null
  updateTime: string | null
  updateName: string | null
}

export interface CreatePermissionPayload {
  code: string
  name: string
  domain: PermissionDomain
  type: number
  parentId?: number | null
  path?: string | null
  icon?: string | null
  sortOrder: number
}

export interface UpdatePermissionPayload {
  name: string
  domain: PermissionDomain
  type: number
  parentId?: number | null
  path?: string | null
  icon?: string | null
  sortOrder: number
}

export function listPermissions(domain?: PermissionDomain): Promise<PermissionRow[]> {
  const q = domain ? `?domain=${encodeURIComponent(domain)}` : ''
  return request<PermissionRow[]>(`/permissions${q}`)
}

export function createPermission(payload: CreatePermissionPayload): Promise<number> {
  return request<number>('/permissions', { method: 'POST', body: JSON.stringify(payload) })
}

export function updatePermission(id: number, payload: UpdatePermissionPayload): Promise<null> {
  return request<null>(`/permissions/${id}`, { method: 'PUT', body: JSON.stringify(payload) })
}

export function updatePermissionStatus(id: number, enabled: number): Promise<null> {
  return request<null>(`/permissions/${id}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ enabled }),
  })
}

export function deletePermission(id: number): Promise<null> {
  return request<null>(`/permissions/${id}`, { method: 'DELETE' })
}
