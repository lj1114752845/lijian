import { request } from './http'

export interface QcRiskEvidenceReqItem {
  name?: string
  requireNote?: boolean
  requirePhoto?: boolean
  requireVideo?: boolean
  requireFile?: boolean
}

export interface QcRiskEvidenceForm {
  key: string
  name: string
  config: string
  data?: string | null
  labels?: string[]
  hasMedia?: boolean
  status?: number
  statusLabel?: string
  done?: boolean
}

export interface QcRiskMeasure {
  id: number
  caseId: number
  content: string
  source: string
  sourceLabel: string
  tplCode: string | null
  itemCode: string | null
  freq: string | null
  ownerEmpNo: string | null
  ownerName: string | null
  dueDate: string | null
  /** 结论码：-1 待完成 / 1 已完成 / 2 已取消 */
  status: number
  statusLabel: string
  doneNote: string | null
  evidenceForms?: QcRiskEvidenceForm[]
  doneAt: string | null
  doneBy: string | null
  doneName: string | null
  sortOrder: number
}

/** 护理计划侧已开措施（评估默认 / 护士勾选 / 质控开到计划） */
export interface QcRiskClinicalMeasure {
  itemId: string
  planId: string
  tplCode: string
  tplName: string | null
  itemCode: string
  itemName: string
  freq: string | null
  status: number
  statusLabel: string
  defaultMeasure: boolean
  originLabel: string
  executed: boolean
  doneTaskCount: number
  startTime: string | null
  stopTime: string | null
  canCancel: boolean
}

export interface QcRiskCase {
  id: number
  caseNo: string
  riskCode: string
  riskName: string | null
  riskLevel: string
  riskLevelLabel: string
  status: string
  statusLabel: string
  source: string
  sourceLabel: string
  cureNo: string
  wardCode: string | null
  deptCode: string | null
  patientName: string | null
  bedNo: string | null
  ownerEmpNo: string | null
  ownerName: string | null
  enrolledAt: string | null
  clearedAt: string | null
  clearReason: string | null
  clearReasonLabel: string | null
  clearNote: string | null
  remark: string | null
  /** 转归后再入监次数；0=从未重开 */
  reopenCount?: number
  lastReopenedAt?: string | null
  openMeasureCount: number
  measures: QcRiskMeasure[]
  clinicalMeasures?: QcRiskClinicalMeasure[]
}

export interface QcRiskTplItem {
  tplCode: string
  tplName: string | null
  itemCode: string
  itemName: string
  freq: string | null
  execType: string
  oneShot: boolean
  /** 护理已开或高危台账仍 OPEN */
  alreadyOpen?: boolean
  /** 禁用原因：已开立 / 待办中 / 已达执行上限 */
  blockReason?: string | null
  /** 模板项是否配置了完成证据 */
  hasEvidence?: boolean
}

export interface AppendQcRiskTplMeasureResult {
  measureId: number | null
  mode: string
  message: string
}

export const RISK_STATUS_OPTIONS = [
  { label: '在监', value: 'ACTIVE' },
  { label: '转归', value: 'CLEARED' },
  { label: '取消', value: 'CANCELLED' },
]

export const RISK_CODE_OPTIONS = [
  { label: '跌倒', value: 'FALL' },
  { label: '坠床', value: 'BED_FALL' },
  { label: '压力性损伤', value: 'PRESSURE' },
  { label: '导管', value: 'PIPE' },
  { label: '身体约束', value: 'RESTRAINT' },
  { label: '静脉血栓', value: 'VTE' },
  { label: '营养风险', value: 'NUTRITION' },
  { label: '疼痛', value: 'PAIN' },
  { label: '误吸', value: 'ASPIRATION' },
  { label: '走失', value: 'WANDER' },
  { label: '自杀/自伤', value: 'SUICIDE' },
]

export const RISK_LEVEL_OPTIONS = [
  { label: '高危', value: 'HIGH' },
  { label: '中危', value: 'MEDIUM' },
]

/** 人工转归可选原因；出院由 HIS 自动转归，转科不改变在监。 */
export const CLEAR_REASON_OPTIONS = [
  { label: '复评降级', value: 'REASSESS_LOW' },
  { label: '人工转归', value: 'MANUAL' },
  { label: '其他', value: 'OTHER' },
]

export function listRiskCases(params?: {
  status?: string | null
  riskCode?: string | null
}): Promise<QcRiskCase[]> {
  const q = new URLSearchParams()
  if (params?.status) q.set('status', params.status)
  if (params?.riskCode) q.set('riskCode', params.riskCode)
  const suffix = q.toString() ? `?${q}` : ''
  return request<QcRiskCase[]>(`/qc/risk-cases${suffix}`)
}

export function getRiskCase(id: number): Promise<QcRiskCase> {
  return request<QcRiskCase>(`/qc/risk-cases/${id}`)
}

export function clearRiskCase(
  id: number,
  body: { clearReason: string; clearNote?: string | null },
): Promise<null> {
  return request<null>(`/qc/risk-cases/${id}/clear`, {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function cancelRiskCase(id: number): Promise<null> {
  return request<null>(`/qc/risk-cases/${id}/cancel`, { method: 'POST' })
}

export function listRiskTplItems(caseId: number): Promise<QcRiskTplItem[]> {
  return request<QcRiskTplItem[]>(`/qc/risk-cases/${caseId}/tpl-items`)
}

export function appendRiskTplMeasure(
  caseId: number,
  body: {
    tplCode: string
    itemCode: string
    ownerEmpNo?: string | null
    ownerName?: string | null
  },
): Promise<AppendQcRiskTplMeasureResult> {
  return request<AppendQcRiskTplMeasureResult>(`/qc/risk-cases/${caseId}/measures/from-tpl`, {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function addRiskMeasure(
  caseId: number,
  body: {
    content: string
    ownerEmpNo?: string | null
    ownerName?: string | null
    dueDate?: string | null
    sortOrder?: number | null
    evidenceReqs?: QcRiskEvidenceReqItem[] | null
  },
): Promise<number> {
  return request<number>(`/qc/risk-cases/${caseId}/measures`, {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function deleteRiskMeasure(caseId: number, measureId: number): Promise<null> {
  return request<null>(`/qc/risk-cases/${caseId}/measures/${measureId}`, { method: 'DELETE' })
}

export function cancelRiskClinicalMeasure(caseId: number, itemId: string): Promise<null> {
  return request<null>(
    `/qc/risk-cases/${caseId}/clinical-measures/${encodeURIComponent(itemId)}/cancel`,
    { method: 'POST' },
  )
}
