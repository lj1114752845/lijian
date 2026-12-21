import { request } from './http'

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

/** 与质控工作台同源：lmn_qc_adverse_action OPEN 待办 */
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
  cureNo?: string | null
  patientName: string | null
  bedNo: string | null
  sortOrder: number
}

/** 对齐 SheetForm.exportJSON / RecordData */
export interface CompleteAdverseActionBody {
  evidenceKey?: string | null
  evidenceData?: Record<string, unknown> | null
}

export function listMyAdverseActions(): Promise<AdverseActionTodo[]> {
  return request<AdverseActionTodo[]>('/qc/adverse-actions/mine')
}

export function completeMyAdverseAction(
  actionId: number,
  body: CompleteAdverseActionBody = {},
): Promise<null> {
  return request<null>(`/qc/adverse-actions/${actionId}/complete`, {
    method: 'POST',
    body: JSON.stringify({
      evidenceKey: body.evidenceKey ?? null,
      evidenceData: body.evidenceData ?? null,
    }),
  })
}
