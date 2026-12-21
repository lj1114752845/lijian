import { request } from './http'

export interface RoleLookup {
  id: number
  code: string
  name: string
  domain?: string
  permissionCodes: string[]
}

export function listRoleLookups(domain?: string): Promise<RoleLookup[]> {
  const q = domain ? `?domain=${encodeURIComponent(domain)}` : ''
  return request<RoleLookup[]>(`/lookups/roles${q}`)
}

/** 文书可用场景 */
export type SheetScope = 'ASSESS' | 'RECORD'

export interface SheetLookup {
  code: string
  version: number
  name: string
  category: string | null
}

export function listSheetLookups(scope?: SheetScope | null): Promise<SheetLookup[]> {
  const q = scope ? `?scope=${encodeURIComponent(scope)}` : ''
  return request<SheetLookup[]>(`/lookups/sheets${q}`)
}

export interface UserLookup {
  id: number
  empNo: string
  name: string
  defaultDeptId: number | null
  /** 启用角色名称（与 roleCodes 一一对应） */
  roles?: string[]
  /** 启用角色编码 */
  roleCodes?: string[]
}

/** 登录即可；启用职工下拉。传 wardCode 时仅返回该病区范围内账号。 */
export function listUserLookups(wardCode?: string | null): Promise<UserLookup[]> {
  const q = wardCode?.trim()
    ? `?wardCode=${encodeURIComponent(wardCode.trim())}`
    : ''
  return request<UserLookup[]>(`/lookups/users${q}`)
}

export interface DeptLookup {
  id: number
  code: string
  name: string
  type: string
  parentId: number | null
}

/** 登录即可；科室/病区下拉。 */
export function listDeptLookups(): Promise<DeptLookup[]> {
  return request<DeptLookup[]>('/lookups/depts')
}

/** 质控检查执行人角色编码（QC.CHECK_ASSIGNEE_ROLES）；空=不限制。 */
export function listCheckAssigneeRoles(): Promise<string[]> {
  return request<string[]>('/lookups/qc-check-assignee-roles')
}

/** 高危加码措施责任人角色编码（QC.RISK_ASSIGNEE_ROLES）；空=不限制。 */
export function listRiskAssigneeRoles(): Promise<string[]> {
  return request<string[]>('/lookups/qc-risk-assignee-roles')
}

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

/** 登录即可：启用元数据；可按 category 过滤（如 ADVERSE_EVENT_TYPE）。 */
export function listMetadataLookups(category?: string): Promise<MetadataLookup[]> {
  const q = category ? `?category=${encodeURIComponent(category)}` : ''
  return request<MetadataLookup[]>(`/lookups/metadata${q}`)
}
