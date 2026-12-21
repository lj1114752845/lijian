import { request } from './http'

/** 措施证据子项（含已填 RecordData） */
export interface AdverseEvidenceForm {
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

/** 措施摘要（详情只读；含子证据） */
export interface AdverseActionSummary {
  id: number
  eventId?: number
  content: string
  ownerEmpNo: string | null
  ownerName: string | null
  dueDate: string | null
  evidenceForms?: AdverseEvidenceForm[]
  status: number
  statusLabel: string
  doneAt: string | null
  followupResult: string | null
  followupResultLabel: string | null
  followupNote: string | null
  sortOrder: number
}

/** 不良事件（列表 / 详情共用；详情含 measures） */
export interface AdverseEventItem {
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
  title: string
  description: string
  immediateAction: string | null
  reviewComment: string | null
  sourceSheetCode: string | null
  sourceRecordId: string | null
  reporterEmpNo: string
  reporterName: string
  reviewerEmpNo?: string | null
  reviewerName?: string | null
  submittedAt: string | null
  closedAt: string | null
  actions?: AdverseActionSummary[]
}

export function listMyAdverseEvents(status?: string | null): Promise<AdverseEventItem[]> {
  const q = status?.trim() ? `?status=${encodeURIComponent(status.trim())}` : ''
  return request<AdverseEventItem[]>(`/qc/adverse-events/mine${q}`)
}

export function getMyAdverseEvent(id: number): Promise<AdverseEventItem> {
  return request<AdverseEventItem>(`/qc/adverse-events/mine/${id}`)
}

/** 数据范围内台账（护理 clinical:qc-adverse-ward 或质控 qc:adverse:view） */
export function listScopeAdverseEvents(params?: {
  status?: string | null
  eventType?: string | null
  occurrenceKind?: string | null
}): Promise<AdverseEventItem[]> {
  const q = new URLSearchParams()
  const status = params?.status?.trim()
  const eventType = params?.eventType?.trim()
  const occurrenceKind = params?.occurrenceKind?.trim()
  if (status) q.set('status', status)
  if (eventType) q.set('eventType', eventType)
  if (occurrenceKind) q.set('occurrenceKind', occurrenceKind)
  const qs = q.toString()
  return request<AdverseEventItem[]>(`/qc/adverse-events${qs ? `?${qs}` : ''}`)
}

export function getScopeAdverseEvent(id: number): Promise<AdverseEventItem> {
  return request<AdverseEventItem>(`/qc/adverse-events/${id}`)
}

export function updateMyAdverseEvent(
  id: number,
  body: {
    eventType: string
    severity: string
    occurrenceKind?: string | null
    occurredAt: string
    wardCode?: string | null
    deptCode?: string | null
    cureNo?: string | null
    patientName?: string | null
    bedNo?: string | null
    title: string
    description: string
    immediateAction?: string | null
  },
): Promise<null> {
  return request<null>(`/qc/adverse-events/mine/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}

export function submitMyAdverseEvent(id: number): Promise<null> {
  return request<null>(`/qc/adverse-events/mine/${id}/submit`, {
    method: 'POST',
    body: '{}',
  })
}
