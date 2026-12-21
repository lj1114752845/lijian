import { request } from './http'

/** 分类码 → 因素文案；分类清单来自系统配置，程序不内置。 */
export type AdverseFishbone = Record<string, string[]>

export interface AdverseFishboneCategory {
  code: string
  name: string
  sortNo: number
  color?: string | null
}

export interface AdverseFishboneConfig {
  categories: AdverseFishboneCategory[]
  presets: AdverseFishbone
  actionPresets?: string[]
  /** 整改责任人可见角色编码（配置顺序）；空=不限制 */
  assigneeRoles?: string[]
}

export interface AdverseRca {
  id: number
  eventId: number
  reviewSummary: string | null
  directCause: string | null
  rootCause: string | null
  fishbone?: AdverseFishbone | null
  responsibility: string | null
  responsibilityLabel: string | null
  finalized: boolean
  analystEmpNo: string | null
  analystName: string | null
  analyzedAt: string | null
}

export interface AdverseEvidenceForm {
  key: string
  name: string
  config: string
  data?: string | null
  labels?: string[]
  hasMedia?: boolean
  /** 1 草稿 / 2 已完成；未填 0 */
  status?: number
  statusLabel?: string
  done?: boolean
}

export interface AdverseAction {
  id: number
  eventId: number
  content: string
  ownerEmpNo: string | null
  ownerName: string | null
  dueDate: string | null
  evidenceForms?: AdverseEvidenceForm[]
  /** 结论码：-1 未完成 / 1 已完成 / 2 已取消 */
  status: number
  statusLabel: string
  doneAt: string | null
  followupResult: string | null
  followupResultLabel: string | null
  followupNote: string | null
  followupEmpNo: string | null
  followupName: string | null
  followupAt: string | null
  sortOrder: number
}

export interface AdverseEvent {
  id: number
  eventNo: string
  eventType: string
  eventTypeLabel: string
  severity: string
  severityLabel: string
  occurrenceKind: string
  occurrenceKindLabel: string
  status: string
  statusLabel: string
  occurredAt: string
  wardCode: string | null
  wardName?: string | null
  deptCode: string | null
  deptName?: string | null
  cureNo: string | null
  patientName: string | null
  bedNo: string | null
  patientSex?: string | null
  patientAge?: string | null
  title: string
  description: string
  immediateAction: string | null
  reviewComment: string | null
  sourceSheetCode?: string | null
  sourceRecordId?: string | null
  reporterEmpNo: string
  reporterName: string
  reviewerEmpNo: string | null
  reviewerName: string | null
  submittedAt: string | null
  closedAt: string | null
  createTime: string | null
  updateTime: string | null
  rca?: AdverseRca | null
  actions?: AdverseAction[]
}

export const SEVERITY_OPTIONS = [
  { label: 'I级警告', value: 'I' },
  { label: 'II级不良后果', value: 'II' },
  { label: 'III级未造成后果', value: 'III' },
  { label: 'IV级隐患', value: 'IV' },
]

export const KIND_OPTIONS = [
  { label: '已发生', value: 'HAPPENED' },
  { label: '隐患', value: 'HAZARD' },
]

/** 与 nursing `utils/adverseStatus` 同契约。 */
export const STATUS_OPTIONS = [
  { label: '草稿', value: 'DRAFT' },
  { label: '待处理', value: 'SUBMITTED' },
  { label: '已退回', value: 'RETURNED' },
  { label: '分析中', value: 'ANALYZING' },
  { label: '整改中', value: 'IMPROVING' },
  { label: '已结案', value: 'CLOSED' },
]

export const RESPONSIBILITY_OPTIONS = [
  { label: '病区', value: 'WARD' },
  { label: '流程', value: 'PROCESS' },
  { label: '个人', value: 'PERSON' },
  { label: '综合', value: 'MIXED' },
]

export const FOLLOWUP_OPTIONS: { label: string; value: string; type: 'success' | 'warning' | 'error' }[] = [
  { label: '有效', value: 'EFFECTIVE', type: 'success' },
  { label: '部分有效', value: 'PARTIAL', type: 'warning' },
  { label: '无效', value: 'INEFFECTIVE', type: 'error' },
]

export function listAdverseEvents(params?: {
  status?: string | null
  eventType?: string | null
  occurrenceKind?: string | null
  /** 病区精确筛选 */
  wardCode?: string | null
  /** 科室精确筛选 */
  deptCode?: string | null
}): Promise<AdverseEvent[]> {
  const q = new URLSearchParams()
  if (params?.status) q.set('status', params.status)
  if (params?.eventType) q.set('eventType', params.eventType)
  if (params?.occurrenceKind) q.set('occurrenceKind', params.occurrenceKind)
  if (params?.wardCode) q.set('wardCode', params.wardCode)
  if (params?.deptCode) q.set('deptCode', params.deptCode)
  const suffix = q.toString() ? `?${q}` : ''
  return request<AdverseEvent[]>(`/qc/adverse-events${suffix}`)
}

export function getAdverseEvent(id: number): Promise<AdverseEvent> {
  return request<AdverseEvent>(`/qc/adverse-events/${id}`)
}

export interface AdverseSourceSheetItem {
  itemCode: string
  caption: string
  displayValue: string
  value: string | null
  text: string | null
  additionalText: string | null
}

export interface AdverseSourceSheet {
  available: boolean
  message: string | null
  recordId: string | null
  sheetCode: string | null
  sheetName: string | null
  status: number | null
  recordTime: string | null
  submitTime: string | null
  items: AdverseSourceSheetItem[]
}

export function getAdverseSourceSheet(id: number): Promise<AdverseSourceSheet> {
  return request<AdverseSourceSheet>(`/qc/adverse-events/${id}/source-sheet`)
}

/** 评估明细格（对齐护理端 SheetAssessmentDetailCell） */
export interface AdverseSheetDetailCell {
  value?: string | null
  text?: string | null
  additionalText?: string | null
  score?: number | null
  mappingCode?: string | null
}

export interface AdverseSheetAssessment {
  id: string
  sheetCode: string
  sheetName?: string | null
  patientId: string
  visitId?: string | null
  cureNo: string
  recordTime?: string | null
  submitTime?: string | null
  score: number
  status: number
  signerId?: string | null
  signerName?: string | null
  signTime?: string | null
  details: Record<string, AdverseSheetDetailCell>
}

export interface AdverseSheetConfig {
  code: string
  name: string
  version: number
  category?: string | null
  enabled?: number
  sortOrder?: number
  tags?: string | null
  extProperties?: unknown
  ceDocument?: unknown
  items: Array<{
    code: string
    caption: string
    controlType: string
    sortOrder?: number
    groupName?: string | null
    mappingCode?: string | null
    optionSourceScript?: string | null
    preloadScript?: string | null
    triggerFields?: string | null
    uiExpr?: string | null
    dataExpr?: string | null
    onClickScript?: string | null
    extProperties?: unknown
    options?: Array<{
      value: string
      text: string
      parent?: string | null
      sortOrder?: number
      isDefault?: number
      weightedScore?: number
      allowAdditional?: number
      extProperties?: unknown
    }> | null
  }>
}

export interface AdverseSourceSheetPreview {
  available: boolean
  message: string | null
  record: AdverseSheetAssessment | null
  config: AdverseSheetConfig | null
}

export function getAdverseSourceSheetPreview(id: number): Promise<AdverseSourceSheetPreview> {
  return request<AdverseSourceSheetPreview>(`/qc/adverse-events/${id}/source-sheet/preview`)
}

export function startAnalysisAdverseEvent(id: number, comment?: string): Promise<null> {
  return request<null>(`/qc/adverse-events/${id}/start-analysis`, {
    method: 'POST',
    body: JSON.stringify({ comment: comment || null }),
  })
}

export function returnAdverseEvent(id: number, comment: string): Promise<null> {
  return request<null>(`/qc/adverse-events/${id}/return`, {
    method: 'POST',
    body: JSON.stringify({ comment }),
  })
}

export function saveAdverseRca(
  id: number,
  payload: {
    reviewSummary?: string | null
    directCause?: string | null
    rootCause?: string | null
    fishbone?: AdverseFishbone | null
    responsibility?: string | null
    finalize?: boolean
  },
): Promise<null> {
  return request<null>(`/qc/adverse-events/${id}/rca`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  })
}

export function getAdverseFishboneConfig(): Promise<AdverseFishboneConfig> {
  return request<AdverseFishboneConfig>('/qc/adverse-events/fishbone-config')
}

export function emptyFishbone(codes: string[] = []): AdverseFishbone {
  const out: AdverseFishbone = {}
  for (const code of codes) {
    const c = code.trim()
    if (c) out[c] = []
  }
  return out
}

export function fishboneHasItems(bone: AdverseFishbone | null | undefined): boolean {
  if (!bone) return false
  return Object.values(bone).some((items) => (items?.length || 0) > 0)
}

/** 鱼骨因素汇总成根本原因草稿文案 */
export function fishboneToRootCauseText(
  bone: AdverseFishbone | null | undefined,
  categories: AdverseFishboneCategory[] = [],
): string {
  if (!bone) return ''
  const labelOf = new Map(categories.map((c) => [c.code, c.name]))
  const lines: string[] = []
  const codes =
    categories.length > 0
      ? categories.map((c) => c.code)
      : Object.keys(bone)
  for (const code of codes) {
    const label = labelOf.get(code) || code
    for (const it of bone[code] || []) {
      const t = it.trim()
      if (t) lines.push(`${label}：${t}`)
    }
  }
  return lines.join('；')
}

export interface AdverseActionTodo {
  id: number
  eventId: number
  eventNo: string
  eventTitle: string
  eventStatus: string
  eventStatusLabel: string
  eventType: string
  eventTypeLabel: string
  content: string
  ownerEmpNo: string | null
  ownerName: string | null
  dueDate: string | null
  evidenceForms?: AdverseEvidenceForm[]
  /** 结论码：-1 未完成 / 1 已完成 / 2 已取消 */
  status: number
  statusLabel: string
  followupResult?: string | null
  followupNote?: string | null
  wardCode: string | null
  deptCode: string | null
  patientName: string | null
  bedNo: string | null
  sortOrder: number
}

/** 责任人自助完成（不要求 qc:adverse:view） */
export function completeMyAdverseAction(
  actionId: number,
  body: { evidenceKey?: string | null; evidenceData?: Record<string, unknown> | null } = {},
): Promise<null> {
  return request<null>(`/qc/adverse-actions/${actionId}/complete`, {
    method: 'POST',
    body: JSON.stringify({
      evidenceKey: body.evidenceKey ?? null,
      evidenceData: body.evidenceData ?? null,
    }),
  })
}

export type AdverseEvidenceReqItem = {
  name: string
  requireNote?: boolean
  requirePhoto?: boolean
  requireVideo?: boolean
  requireFile?: boolean
}

export function addAdverseAction(
  id: number,
  payload: {
    content: string
    ownerEmpNo: string
    ownerName: string
    dueDate?: string | null
    evidenceReqs?: AdverseEvidenceReqItem[]
    sortOrder?: number
  },
): Promise<number> {
  return request<number>(`/qc/adverse-events/${id}/actions`, {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export function updateAdverseAction(
  id: number,
  actionId: number,
  payload: {
    content: string
    ownerEmpNo: string
    ownerName: string
    dueDate?: string | null
    evidenceReqs?: AdverseEvidenceReqItem[]
    sortOrder?: number
  },
): Promise<null> {
  return request<null>(`/qc/adverse-events/${id}/actions/${actionId}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  })
}

export function deleteAdverseAction(id: number, actionId: number): Promise<null> {
  return request<null>(`/qc/adverse-events/${id}/actions/${actionId}`, { method: 'DELETE' })
}

export function followupAdverseAction(
  id: number,
  actionId: number,
  result: string,
  note?: string,
): Promise<null> {
  return request<null>(`/qc/adverse-events/${id}/actions/${actionId}/followup`, {
    method: 'POST',
    body: JSON.stringify({ result, note: note || null }),
  })
}

export function closeAdverseEvent(id: number, comment?: string): Promise<null> {
  return request<null>(`/qc/adverse-events/${id}/close`, {
    method: 'POST',
    body: JSON.stringify({ comment: comment || null }),
  })
}
