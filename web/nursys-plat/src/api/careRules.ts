import { request } from './http'

export interface CareRuleRow {
  code: string
  name: string
  sourceType: string
  sourceCode: string
  enabled: number
  priority: number
  wardScope: string
  /** 有序分支 [{when, then}, …]；引擎短路取首个命中 */
  branchesJson: string
}

export interface CareRulePayload {
  code?: string
  name: string
  sourceType: string
  sourceCode: string
  enabled: number
  priority: number
  wardScope: string
  branchesJson: string
}

export interface CareTplLookup {
  code: string
  name: string
}

/** ward_scope：`*` = 全部；否则逗号分隔多选病区码 */
export function parseWardScope(raw: string | null | undefined): { all: boolean; codes: string[] } {
  const s = (raw ?? '').trim()
  if (!s || s === '*') return { all: true, codes: [] }
  const codes = s
    .split(',')
    .map((x) => x.trim())
    .filter((x) => x.length > 0 && x !== '*')
  if (codes.length === 0) return { all: true, codes: [] }
  return { all: false, codes }
}

export function formatWardScope(all: boolean, codes: string[]): string {
  if (all) return '*'
  const uniq: string[] = []
  const seen = new Set<string>()
  for (const c of codes) {
    const t = c.trim()
    if (!t || t === '*') continue
    const key = t.toUpperCase()
    if (seen.has(key)) continue
    seen.add(key)
    uniq.push(t)
  }
  return uniq.length === 0 ? '*' : uniq.join(',')
}

/** SHEET 默认：中高危开措施包 / 非中高危停措施+清标（灰区无 LEVEL 则空操作）；用 Item.项码，勿写 ItemMap */
export const DEFAULT_BRANCHES_JSON = JSON.stringify(
  [
    {
      when: 'Item.LEVEL.Value in ["M", "H"]',
      then: [{ type: 'applyTpl', tpl: 'FALL_CARE', reason: '跌倒中高危' }],
    },
    {
      when: '$exists(Item.LEVEL.Value) and $not(Item.LEVEL.Value in ["M", "H"])',
      then: [{ type: 'stopTpl', tpl: 'FALL_CARE', reason: '跌倒非中高危' }],
    },
  ],
  null,
  2,
)

/** 任务完成流程默认草稿：皮试核对 → 开皮试结果包 */
export const DEFAULT_TASK_BRANCHES_JSON = JSON.stringify(
  [
    {
      when: 'Data.taskType = "his_skin_test"',
      then: [{ type: 'applyTpl', tpl: 'SKIN_RESULT_CARE', reason: '皮试结果填报' }],
    },
  ],
  null,
  2,
)

export const CARE_SOURCE_TYPES = [
  { label: '文书 SHEET', value: 'SHEET' },
  { label: '任务 TASK', value: 'TASK' },
  { label: 'HIS 入站 HIS', value: 'HIS' },
  { label: 'HIS 出站 HIS_OUT', value: 'HIS_OUT' },
] as const

export const TASK_SOURCE_CODES = [{ label: '任务完成 TASK_COMPLETED', value: 'TASK_COMPLETED' }] as const

/**
 * HIS 入站标准事件码（对齐 HisEventCodes；主数据 DICT/EMPLOYEE 无就诊上下文，不列入）。
 * 落库成功后均会 publish 规则（Data 因事件而异）。
 */
export const HIS_SOURCE_CODES = [
  { label: '入院 PATIENT_ADMIT', value: 'PATIENT_ADMIT' },
  { label: '就诊更新 PATIENT_UPDATE', value: 'PATIENT_UPDATE' },
  { label: '转科 PATIENT_TRANSFER', value: 'PATIENT_TRANSFER' },
  { label: '出院 PATIENT_DISCHARGE', value: 'PATIENT_DISCHARGE' },
  { label: '取消入院 PATIENT_ADMIT_CANCEL', value: 'PATIENT_ADMIT_CANCEL' },
  { label: '取消转科 PATIENT_TRANSFER_CANCEL', value: 'PATIENT_TRANSFER_CANCEL' },
  { label: '取消出院 PATIENT_DISCHARGE_CANCEL', value: 'PATIENT_DISCHARGE_CANCEL' },
  { label: '过敏更新 PATIENT_ALLERGY_UPDATE', value: 'PATIENT_ALLERGY_UPDATE' },
  { label: '隔离更新 PATIENT_ISOLATION_UPDATE', value: 'PATIENT_ISOLATION_UPDATE' },
  { label: '手术安排 SURGERY_UPSERT', value: 'SURGERY_UPSERT' },
  { label: '医嘱 ORDER_UPSERT', value: 'ORDER_UPSERT' },
  { label: '执行计划 ORDER_EXEC_PLAN', value: 'ORDER_EXEC_PLAN' },
  { label: '检验申请 LAB_REQUEST', value: 'LAB_REQUEST' },
  { label: '标本登记 SPECIMEN_UPSERT', value: 'SPECIMEN_UPSERT' },
  { label: '检查申请 EXAM_REQUEST', value: 'EXAM_REQUEST' },
  { label: '诊断 DIAGNOSIS_UPSERT', value: 'DIAGNOSIS_UPSERT' },
  { label: '检验结果 LAB_RESULT', value: 'LAB_RESULT' },
  { label: '检查结果 EXAM_RESULT', value: 'EXAM_RESULT' },
  { label: '危急值上报 CRITICAL_RAISED', value: 'CRITICAL_RAISED' },
  { label: '危急值更新 CRITICAL_UPDATED', value: 'CRITICAL_UPDATED' },
  { label: '危急值作废 CRITICAL_CANCELLED', value: 'CRITICAL_CANCELLED' },
  { label: '发血 BLOOD_ISSUE', value: 'BLOOD_ISSUE' },
] as const

/** HIS 出站 intent（出站 SUCCESS 后触发；对齐 HisOutboundIntents） */
export const HIS_OUT_SOURCE_CODES = [
  { label: '医嘱执行 ORDER_EXEC', value: 'ORDER_EXEC' },
  { label: '医嘱审核 ORDER_REVIEW', value: 'ORDER_REVIEW' },
  { label: '皮试结果 SKIN_TEST', value: 'SKIN_TEST' },
  { label: '危急值确认 CRITICAL_ACK', value: 'CRITICAL_ACK' },
  { label: '检查危急值确认 EXAM_CRITICAL_ACK', value: 'EXAM_CRITICAL_ACK' },
  { label: '输血事件 BLOOD_EVENT', value: 'BLOOD_EVENT' },
] as const

/** 入站衍生标默认草稿：Data 布尔 → 打/清风险标 */
export const DEFAULT_HIS_BRANCHES_JSON = JSON.stringify(
  [
    {
      when: 'Data.hasOpenSurgery = true',
      then: [{ type: 'riskTag', code: 'SURGERY', action: 'set' }],
    },
    {
      when: 'Data.hasOpenSurgery = false',
      then: [{ type: 'riskTag', code: 'SURGERY', action: 'clear' }],
    },
  ],
  null,
  2,
)

export function listCareRules(sourceType?: string | null): Promise<CareRuleRow[]> {
  const q = new URLSearchParams()
  const t = sourceType?.trim()
  if (t) q.set('sourceType', t)
  const qs = q.toString()
  return request<CareRuleRow[]>(`/care-rules${qs ? `?${qs}` : ''}`)
}

export function listCareTemplates(): Promise<CareTplLookup[]> {
  return request<CareTplLookup[]>('/care-rules/templates')
}

export function createCareRule(payload: CareRulePayload & { code: string }): Promise<string> {
  return request<string>('/care-rules', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export function updateCareRule(code: string, payload: CareRulePayload): Promise<null> {
  return request<null>(`/care-rules/${encodeURIComponent(code)}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  })
}

export function updateCareRuleStatus(code: string, enabled: number): Promise<null> {
  return request<null>(`/care-rules/${encodeURIComponent(code)}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ enabled }),
  })
}

export function deleteCareRule(code: string): Promise<null> {
  return request<null>(`/care-rules/${encodeURIComponent(code)}`, { method: 'DELETE' })
}

export interface CareTplRow {
  code: string
  name: string
  memo?: string | null
  wardScope: string
  enabled: number
  sortNo: number
}

export interface CareTplPayload {
  code?: string
  name: string
  memo?: string | null
  wardScope: string
  enabled: number
  sortNo: number
}

export interface CareEvidenceReqItem {
  name?: string
  requireNote?: boolean
  requirePhoto?: boolean
  requireVideo?: boolean
  requireFile?: boolean
}

export interface CareScanStep {
  op?: string
  label: string
  expect: string
  scope?: string
}

export interface CareTplItemRow {
  id: string
  tplCode: string
  itemCode: string
  itemName: string
  freq?: string | null
  execType: string
  execRef?: string | null
  execAction?: string | null
  autoExec: number
  /** 仅间隔措施本就诊累计生成上限；null/-1=不限；N≥1=上限；ST 忽略 */
  execLimit?: number | null
  evidenceReqs?: CareEvidenceReqItem[] | null
  /** 完成前置扫码；空=开任务不强制扫码 */
  beforeComplete?: CareScanStep[] | null
  enabled: number
  sortNo: number
}

export interface CareTplItemPayload {
  itemCode: string
  itemName: string
  freq?: string | null
  execType: string
  execRef?: string | null
  execAction?: string | null
  autoExec: number
  execLimit?: number | null
  evidenceReqs?: CareEvidenceReqItem[]
  beforeComplete?: CareScanStep[]
  enabled: number
  sortNo: number
}

export function listCareTpls(): Promise<CareTplRow[]> {
  return request<CareTplRow[]>('/care-tpls')
}

export function createCareTpl(payload: CareTplPayload & { code: string }): Promise<string> {
  return request<string>('/care-tpls', { method: 'POST', body: JSON.stringify(payload) })
}

export function updateCareTpl(code: string, payload: CareTplPayload): Promise<null> {
  return request<null>(`/care-tpls/${encodeURIComponent(code)}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  })
}

export function updateCareTplStatus(code: string, enabled: number): Promise<null> {
  return request<null>(`/care-tpls/${encodeURIComponent(code)}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ enabled }),
  })
}

export function deleteCareTpl(code: string): Promise<null> {
  return request<null>(`/care-tpls/${encodeURIComponent(code)}`, { method: 'DELETE' })
}

export function listCareTplItems(code: string): Promise<CareTplItemRow[]> {
  return request<CareTplItemRow[]>(`/care-tpls/${encodeURIComponent(code)}/items`)
}

export function createCareTplItem(code: string, payload: CareTplItemPayload): Promise<string> {
  return request<string>(`/care-tpls/${encodeURIComponent(code)}/items`, {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export function updateCareTplItem(code: string, id: string, payload: CareTplItemPayload): Promise<null> {
  return request<null>(`/care-tpls/${encodeURIComponent(code)}/items/${encodeURIComponent(id)}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  })
}

export function deleteCareTplItem(code: string, id: string): Promise<null> {
  return request<null>(`/care-tpls/${encodeURIComponent(code)}/items/${encodeURIComponent(id)}`, {
    method: 'DELETE',
  })
}

