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
  /** 仅 includeDetails=true 返回 */
  signerId?: string | null
  signerName?: string | null
  signTime?: string | null
  /** 仅 includeDetails=true 返回 */
  details?: Record<string, SheetAssessmentDetailCell> | null
  createTime?: string | null
  createName?: string | null
  updateTime?: string | null
  updateName?: string | null
}

export interface SheetAssessmentData extends SheetAssessmentSummary {
  createBy?: string | null
  updateBy?: string | null
  details: Record<string, SheetAssessmentDetailCell>
}

export interface CareRuleRunFail {
  ruleCode?: string | null
  message: string
}

export interface SheetAssessmentId {
  id: string
  /** 归档命中可选措施提示时返回 */
  measurePrompt?: CareMeasurePrompt | null
  /** 归档已成功，但规则 then 部分失败（不挡归档） */
  ruleRunFailures?: CareRuleRunFail[] | null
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

export interface SheetAssessmentListParams {
  cureNo: string
  sheetCode?: string
  status?: 1 | 2
  /** ISO-8601，含；按 record_time 过滤 */
  from?: string
  /** ISO-8601，含；按 record_time 过滤 */
  to?: string
  includeDetails?: boolean
  /** ASSESS=评估历史（排除评估隐藏）；RECORD=护理记录历史（仅记录可见） */
  scope?: 'ASSESS' | 'RECORD'
}

export function listSheetAssessments(
  params: SheetAssessmentListParams & { includeDetails: true },
): Promise<SheetAssessmentData[]>
export function listSheetAssessments(params: SheetAssessmentListParams): Promise<SheetAssessmentSummary[]>
export function listSheetAssessments(params: SheetAssessmentListParams): Promise<SheetAssessmentSummary[]> {
  const q = new URLSearchParams()
  q.set('cureNo', params.cureNo)
  if (params.sheetCode) q.set('sheetCode', params.sheetCode)
  if (params.status != null) q.set('status', String(params.status))
  if (params.from) q.set('from', params.from)
  if (params.to) q.set('to', params.to)
  if (params.includeDetails) q.set('includeDetails', 'true')
  if (params.scope) q.set('scope', params.scope)
  return request<SheetAssessmentSummary[]>(`/sheet-assessments?${q}`)
}

/** 打开回显：服务端从 sheet_record.details_json 解析，不查明细表 */
export function openSheetAssessment(id: string): Promise<SheetAssessmentData> {
  return request<SheetAssessmentData>(`/sheet-assessments/${encodeURIComponent(id)}`)
}

/** 删除草稿（仅 status=1 可删；归档服务端 409 拒绝） */
export function deleteSheetAssessment(id: string): Promise<void> {
  return request<void>(`/sheet-assessments/${encodeURIComponent(id)}`, { method: 'DELETE' })
}

export function saveSheetAssessmentDraft(body: {
  id?: string | null
  sheetCode: string
  /** 新建时可省略，由服务端按 cureNo 派生；显式值必须一致。 */
  patientId?: string | null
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
