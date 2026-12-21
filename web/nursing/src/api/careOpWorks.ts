import { request } from './http'
import type { LabWorkItem } from './labWorks'

/** 护理治疗两类（CARE_OP / CARE_OP_SCAN）作业列表；形状与标本采集一致。 */
export function listCareOpWorks(params: {
  wardCode?: string
  cureNo?: string
  status?: string
  myPatients?: boolean
}): Promise<LabWorkItem[]> {
  const q = new URLSearchParams()
  if (params.wardCode) q.set('wardCode', params.wardCode)
  if (params.cureNo) q.set('cureNo', params.cureNo)
  if (params.status) q.set('status', params.status)
  if (params.myPatients) q.set('myPatients', 'true')
  return request<LabWorkItem[]>(`/care-op/works?${q}`)
}
