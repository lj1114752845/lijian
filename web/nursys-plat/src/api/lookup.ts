import { request } from './http'
import type { SheetConfig } from './sheet'

/** 登录即可拉取的启用科室/病区，给下拉用 */
export interface DeptLookup {
  id: number
  code: string
  name: string
  type: string
  parentId: number | null
}

/** 登录即可：启用账号 */
export interface UserLookup {
  id: number
  empNo: string
  name: string
  defaultDeptId: number | null
}

/** 登录即可：启用角色 */
export interface RoleLookup {
  id: number
  code: string
  name: string
  domain: 'CLINICAL' | 'QC' | 'PLAT' | string
  permissionCodes: string[]
}

/** 登录即可：启用权限点 */
export interface PermissionLookup {
  id: number
  code: string
  name: string
  domain: 'CLINICAL' | 'QC' | 'PLAT' | string
  type: number
  parentId: number | null
  path: string | null
  icon: string | null
  sortOrder: number
}

export function listDeptLookups(): Promise<DeptLookup[]> {
  return request<DeptLookup[]>('/lookups/depts')
}

/** 可选 wardCode：仅该病区范围内启用账号 */
export function listUserLookups(wardCode?: string | null): Promise<UserLookup[]> {
  const q = wardCode?.trim()
    ? `?wardCode=${encodeURIComponent(wardCode.trim())}`
    : ''
  return request<UserLookup[]>(`/lookups/users${q}`)
}

export function listRoleLookups(domain?: string): Promise<RoleLookup[]> {
  const q = domain ? `?domain=${encodeURIComponent(domain)}` : ''
  return request<RoleLookup[]>(`/lookups/roles${q}`)
}

export function listPermissionLookups(domain?: string): Promise<PermissionLookup[]> {
  const q = domain ? `?domain=${encodeURIComponent(domain)}` : ''
  return request<PermissionLookup[]>(`/lookups/permissions${q}`)
}

/** 文书可用场景 */
export type SheetScope = 'ASSESS' | 'RECORD'

export interface SheetLookup {
  code: string
  name: string
  category: string | null
}

/** 当前护士个人常用文书（目录顶部「常用」） */
export interface SheetFrequentLookup extends SheetLookup {
  useCount: number
}

export function listSheetLookups(scope?: SheetScope | null): Promise<SheetLookup[]> {
  const q = scope ? `?scope=${encodeURIComponent(scope)}` : ''
  return request<SheetLookup[]>(`/lookups/sheets${q}`)
}

export function listFrequentSheets(limit = 8): Promise<SheetFrequentLookup[]> {
  return request<SheetFrequentLookup[]>(`/lookups/sheets/frequent?limit=${limit}`)
}

export function getSheetLookupConfig(code: string): Promise<SheetConfig> {
  return request(`/lookups/sheets/${encodeURIComponent(code)}/config`)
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

/** 登录即可：启用元数据；可按 category 过滤 */
export function listMetadataLookups(category?: string): Promise<MetadataLookup[]> {
  const q = category ? `?category=${encodeURIComponent(category)}` : ''
  return request<MetadataLookup[]>(`/lookups/metadata${q}`)
}

/** 文书 CE 纸张参数（系统配置 SHEET.PAGE_MARGINS 等） */
export interface SheetCePage {
  /** [上, 右, 下, 左] px */
  margins: number[]
}

export function getSheetCePage(): Promise<SheetCePage> {
  return request<SheetCePage>('/lookups/sheet-ce-page')
}
