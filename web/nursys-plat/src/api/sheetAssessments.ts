import { request } from './http'
import type { CareMeasurePrompt } from './careMeasures'

export interface SheetAssessmentDetailCell {
  value?: string | null
  text?: string | null
  additionalText?: string | null
  score?: number | null
  mappingCode?: string | null
}

export interface SheetAssessmentSummary {
  id: string
  sheetCode: string
  sheetName?: string | null
  patientId: string
  visitId?: string | null
  cureNo: string
  recordTime?: string | null
  submitTime?: string | null
  score: number
  status: 1 | 2
  createTime?: string | null
  createName?: string | null
  updateTime?: string | null
  updateName?: string | null
}

export interface SheetAssessmentData {
  id: string
  sheetCode: string
  sheetName?: string | null
  patientId: string
  visitId?: string | null
  cureNo: string
  recordTime?: string | null
  submitTime?: string | null
  score: number
  status: 1 | 2
  signerId?: string | null
  signerName?: string | null
  signTime?: string | null
  createTime?: string | null
  createBy?: string | null
  createName?: string | null
  updateTime?: string | null
  updateBy?: string | null
  updateName?: string | null
  details: Record<string, SheetAssessmentDetailCell>
}

export interface SheetAssessmentId {
  id: string
  /** 归档命中可选措施提示时返回 */
  measurePrompt?: CareMeasurePrompt | null
}

/** TableSheet 子行（与单张评估同表；id 为前端预发 32 hex） */
export interface SheetAssessmentChildRecord {
  id: string
  sheetCode: string
  score?: number | null
  recordTime?: string | null
  details: Record<string, SheetAssessmentDetailCell>
  detailsMerge?: boolean
}

export function listSheetAssessments(params: {
  cureNo: string
  sheetCode?: string
  status?: 1 | 2
  /** ISO-8601，含 */
  from?: string
  /** ISO-8601，含 */
  to?: string
}): Promise<SheetAssessmentSummary[]> {
  const q = new URLSearchParams()
  q.set('cureNo', params.cureNo)
  if (params.sheetCode) q.set('sheetCode', params.sheetCode)
  if (params.status != null) q.set('status', String(params.status))
  if (params.from) q.set('from', params.from)
  if (params.to) q.set('to', params.to)
  return request<SheetAssessmentSummary[]>(`/sheet-assessments?${q}`)
}

/** 打开回显：服务端从 sheet_record.details_json 解析，不查明细表 */
export function openSheetAssessment(id: string): Promise<SheetAssessmentData> {
  return request<SheetAssessmentData>(`/sheet-assessments/${encodeURIComponent(id)}`)
}

export function saveSheetAssessmentDraft(body: {
  id?: string | null
  sheetCode: string
  patientId: string
  cureNo: string
  visitId?: string | null
  score?: number | null
  recordTime?: string | null
  details: Record<string, SheetAssessmentDetailCell>
  /** true：增量合并 details（配合引擎 changedOnly） */
  detailsMerge?: boolean
  /** TableSheet：父项 code → 子记录；与父单同事务 */
  subSheets?: Record<string, SheetAssessmentChildRecord[]> | null
}): Promise<SheetAssessmentId> {
  return request<SheetAssessmentId>('/sheet-assessments/draft', {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}

export function submitSheetAssessment(body: {
  id?: string | null
  sheetCode?: string | null
  patientId?: string | null
  cureNo?: string | null
  visitId?: string | null
  score?: number | null
  recordTime?: string | null
  details?: Record<string, SheetAssessmentDetailCell> | null
  detailsMerge?: boolean
  /** SHEET 任务入口归档时传入，服务端完成该任务 */
  nurseTaskId?: string | null
  /** TableSheet：父项 code → 子记录；与父单同事务 */
  subSheets?: Record<string, SheetAssessmentChildRecord[]> | null
}): Promise<SheetAssessmentId> {
  return request<SheetAssessmentId>('/sheet-assessments/submit', {
    method: 'POST',
    body: JSON.stringify(body),
  })
}
