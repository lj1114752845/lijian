import { request } from './http'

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
  reopenCount?: number
  lastReopenedAt?: string | null
  openMeasureCount: number
  measures?: Array<{
    id: number
    content: string
    status: string
    statusLabel: string
    ownerName: string | null
    dueDate: string | null
  }>
}

export const RISK_STATUS_OPTIONS = [
  { label: '在监', value: 'ACTIVE' },
  { label: '转归', value: 'CLEARED' },
  { label: '取消', value: 'CANCELLED' },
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
