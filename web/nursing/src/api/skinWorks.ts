import { request } from './http'

export interface SkinWorkItem {
  id: string
  category: string
  status: number
  currentAction?: string | null
  cureNo: string
  patientId: string
  visitId?: string | null
  wardCode?: string | null
  title: string
  barcode?: string | null
  sourceType: string
  sourceRefId: string
  sheetCode?: string | null
  payload?: Record<string, unknown> | null
  beforeComplete?: Array<Record<string, unknown>> | null
  nextActionName?: string | null
  nextSheetCode?: string | null
  requireSecondCheck?: boolean
  planTime?: string | null
  dueTime?: string | null
  startedAt?: string | null
  endedAt?: string | null
}

export function listSkinWorks(params: {
  wardCode?: string
  cureNo?: string
  status?: string
  myPatients?: boolean
}): Promise<SkinWorkItem[]> {
  const q = new URLSearchParams()
  if (params.wardCode) q.set('wardCode', params.wardCode)
  if (params.cureNo) q.set('cureNo', params.cureNo)
  if (params.status) q.set('status', params.status)
  if (params.myPatients) q.set('myPatients', 'true')
  return request<SkinWorkItem[]>(`/skin/works?${q}`)
}
