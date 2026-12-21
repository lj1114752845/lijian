import { request } from './http'
import { appendPageParams, type PageResult } from './paging'

export type { PageResult } from './paging'

export interface SheetSummary {
  code: string
  name: string
  category: string | null
  categoryName?: string | null
  enabled: number
  sortOrder: number
  tags: string | null
  createTime: string | null
  createName: string | null
  updateTime: string | null
  updateName: string | null
}

export interface SheetItem {
  sheetCode: string
  code: string
  caption: string
  controlType: string
  sortOrder: number
  groupName: string | null
  /** 可选业务映射码（列保留；抽数走 EXTRACT / Item.<项码>） */
  mappingCode: string | null
  optionSourceScript: string | null
  preloadScript: string | null
  triggerFields: string | null
  uiExpr: string | null
  dataExpr: string | null
  extProperties: string | null
  optionCount: number
  staticOptionsAllowed: boolean
  createTime: string | null
  createName: string | null
  updateTime: string | null
  updateName: string | null
}

export interface SheetItemOption {
  id: number
  sheetCode: string
  itemCode: string
  value: string
  text: string
  parent: string | null
  sortOrder: number
  isDefault: number
  weightedScore: number
  allowAdditional: number
  extProperties: string | null
  createTime: string | null
  createName: string | null
  updateTime: string | null
  updateName: string | null
}

export interface CreateSheetPayload {
  code: string
  name: string
  category?: string | null
  sortOrder: number
  tags?: string | null
  /** 1=护理记录页可见并可查询 */
  recordVisible?: number
  /** 1=评估目录与评估历史不可见 */
  assessHidden?: number
  extProperties?: string | null
}

export interface UpdateSheetPayload {
  name: string
  category?: string | null
  sortOrder: number
  tags?: string | null
  /** 1=护理记录页可见并可查询 */
  recordVisible?: number
  /** 1=评估目录与评估历史不可见 */
  assessHidden?: number
  extProperties?: string | null
}

export interface UpsertItemPayload {
  code: string
  caption: string
  controlType: string
  sortOrder: number
  groupName?: string | null
  mappingCode?: string | null
  optionSourceScript?: string | null
  preloadScript?: string | null
  triggerFields?: string | null
  uiExpr?: string | null
  dataExpr?: string | null
  extProperties?: string | null
}

export interface UpsertOptionPayload {
  value: string
  text: string
  parent?: string | null
  sortOrder: number
  isDefault: number
  weightedScore: number
  allowAdditional: number
  extProperties?: string | null
}

export const CONTROL_TYPES = [
  'Text',
  'Number',
  'Memo',
  'Date',
  'DateTime',
  'Time',
  'Bool',
  'Select',
  'Combobox',
  'MultiSelect',
  'Radio',
  'Checkbox',
  'DataSource',
  'Hidden',
  'TableSheet',
] as const

export function listSheetSummaries(params?: {
  page?: number
  pageSize?: number
  /** 普通类别码；缺省不限 */
  category?: string | null
  /** code / name 模糊搜索 */
  q?: string | null
}): Promise<PageResult<SheetSummary>> {
  const qs = new URLSearchParams()
  appendPageParams(qs, params)
  const category = params?.category?.trim()
  if (category) qs.set('category', category)
  const keyword = params?.q?.trim()
  if (keyword) qs.set('q', keyword)
  const qstr = qs.toString()
  return request(`/sheets${qstr ? `?${qstr}` : ''}`)
}

export function createSheet(payload: CreateSheetPayload): Promise<null> {
  return request('/sheets', { method: 'POST', body: JSON.stringify(payload) })
}

export function updateSheet(code: string, payload: UpdateSheetPayload): Promise<null> {
  return request(`/sheets/${encodeURIComponent(code)}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  })
}

export function updateSheetStatus(code: string, enabled: number): Promise<null> {
  return request(`/sheets/${encodeURIComponent(code)}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ enabled }),
  })
}

export function deleteSheet(code: string): Promise<null> {
  return request(`/sheets/${encodeURIComponent(code)}`, { method: 'DELETE' })
}

export function listSheetItems(
  code: string,
  params?: { page?: number; pageSize?: number },
): Promise<PageResult<SheetItem>> {
  const q = new URLSearchParams()
  appendPageParams(q, params)
  const qs = q.toString()
  return request(`/sheets/${encodeURIComponent(code)}/items${qs ? `?${qs}` : ''}`)
}

export function createSheetItem(code: string, payload: UpsertItemPayload): Promise<null> {
  return request(`/sheets/${encodeURIComponent(code)}/items`, {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export function updateSheetItem(
  code: string,
  itemCode: string,
  payload: UpsertItemPayload,
): Promise<null> {
  return request(`/sheets/${encodeURIComponent(code)}/items/${encodeURIComponent(itemCode)}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  })
}

export function deleteSheetItem(code: string, itemCode: string): Promise<null> {
  return request(`/sheets/${encodeURIComponent(code)}/items/${encodeURIComponent(itemCode)}`, {
    method: 'DELETE',
  })
}

export function listSheetOptions(code: string, itemCode: string): Promise<SheetItemOption[]> {
  return request(`/sheets/${encodeURIComponent(code)}/items/${encodeURIComponent(itemCode)}/options`)
}

export function createSheetOption(
  code: string,
  itemCode: string,
  payload: UpsertOptionPayload,
): Promise<number> {
  return request(`/sheets/${encodeURIComponent(code)}/items/${encodeURIComponent(itemCode)}/options`, {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export function updateSheetOption(id: number, payload: UpsertOptionPayload): Promise<null> {
  return request(`/sheet-options/${id}`, { method: 'PUT', body: JSON.stringify(payload) })
}

export function deleteSheetOption(id: number): Promise<null> {
  return request(`/sheet-options/${id}`, { method: 'DELETE' })
}

/** 填写/预览完整模板（对齐 @sheet/core SheetConfigData） */
export interface SheetConfigOption {
  value: string
  text: string
  parent?: string | null
  sortOrder?: number | null
  isDefault?: number | null
  weightedScore?: number | null
  allowAdditional?: number | null
  extProperties?: Record<string, unknown> | null
}

export interface SheetConfigItem {
  code: string
  caption: string
  controlType: string
  sortOrder?: number | null
  groupName?: string | null
  optionSourceScript?: string | null
  preloadScript?: string | null
  triggerFields?: string | null
  uiExpr?: string | null
  dataExpr?: string | null
  extProperties?: Record<string, unknown> | null
  options?: SheetConfigOption[] | null
}

export interface SheetConfig {
  code: string
  name: string
  category?: string | null
  enabled?: number | null
  sortOrder?: number | null
  tags?: string | null
  /** 1=护理记录页可见并可查询 */
  recordVisible?: number | null
  /** 1=评估目录与评估历史不可见 */
  assessHidden?: number | null
  extProperties?: Record<string, unknown> | null
  /** CE 版式（canvas-editor getValue().data）；缺省为 { main: [] } */
  ceDocument?: unknown
  /** 记录模块 CE 预览版式；未配置为 null */
  recordCeDocument?: unknown
  items: SheetConfigItem[]
}

/** 维护端按编码拉配置（需 plat:access） */
export function getSheetConfig(code: string): Promise<SheetConfig> {
  return request(`/sheets/${encodeURIComponent(code)}/config`)
}

/** 文书模板迁移包（不含 option.id / 审计） */
export interface SheetTransferPackage {
  format: string
  formatVersion: number
  sheets: unknown[]
}

export interface SheetImportResult {
  imported: string[]
  skipped: { code: string; reason: string }[]
  failed: { code: string; reason: string }[]
}

export function exportSheets(codes: string[]): Promise<SheetTransferPackage> {
  return request('/sheets/export', {
    method: 'POST',
    body: JSON.stringify({ codes }),
  })
}

/** 导入前探测哪些编码已在库中占用。 */
export function checkSheetCodesExist(codes: string[]): Promise<{ existing: string[] }> {
  return request('/sheets/codes/exists', {
    method: 'POST',
    body: JSON.stringify({ codes }),
  })
}

export function importSheets(pkg: SheetTransferPackage): Promise<SheetImportResult> {
  return request('/sheets/import', {
    method: 'POST',
    body: JSON.stringify(pkg),
  })
}

/** 保存 CE 版式；ceDocument 为 JSON 文本，空串清空 */
export function updateSheetCeDocument(code: string, ceDocument: string | null): Promise<null> {
  return request(`/sheets/${encodeURIComponent(code)}/ce-document`, {
    method: 'PUT',
    body: JSON.stringify({ ceDocument }),
  })
}

/** 保存记录模块 CE 预览版式 */
export function updateSheetRecordCeDocument(
  code: string,
  recordCeDocument: string | null,
): Promise<null> {
  return request(`/sheets/${encodeURIComponent(code)}/record-ce-document`, {
    method: 'PUT',
    body: JSON.stringify({ recordCeDocument }),
  })
}

export interface SheetSqlExecPayload {
  sql: string
  params?: Record<string, unknown>
  fields?: Record<string, unknown>
  crossSheetData?: Record<string, unknown>
}

export interface SheetSqlExecResult {
  rows: Record<string, unknown>[]
  error?: string | null
}

export function execSheetSql(payload: SheetSqlExecPayload): Promise<SheetSqlExecResult> {
  return request('/sheet-runtime/sql', { method: 'POST', body: JSON.stringify(payload) })
}

export interface SheetHttpProxyPayload {
  method: 'GET' | 'POST' | string
  url: string
  body?: unknown
}

export interface SheetHttpProxyResult {
  status: number
  data?: unknown
  error?: string | null
}

export function proxySheetHttp(payload: SheetHttpProxyPayload): Promise<SheetHttpProxyResult> {
  return request('/sheet-runtime/http', { method: 'POST', body: JSON.stringify(payload) })
}
