import { request } from './http'
import type { CheckEvidenceForm } from './checkIssues'

export type { CheckEvidenceForm }

export interface QcCheckPlanScore {
  id: number
  recordId: number
  itemId: number
  itemContent: string
  itemRole: string
  itemRoleLabel: string
  maxScore: number
  required: boolean
  sortOrder: number
  result: string | null
  resultLabel: string | null
  score: number
  remark: string | null
  evidenceForms?: CheckEvidenceForm[]
}

export interface QcCheckPlanIssue {
  id: number
  recordId: number
  itemId: number | null
  itemContent: string | null
  description: string
  severity: string
  severityLabel: string
  ownerEmpNo?: string | null
  ownerName?: string | null
  dueDate?: string | null
  cureNo?: string | null
  evidenceForms?: CheckEvidenceForm[]
  status: number
  statusLabel: string
  doneNote?: string | null
  doneAt?: string | null
  followupResult?: string | null
  followupResultLabel?: string | null
  followupNote?: string | null
}

export interface QcCheckPlanRecord {
  id: number
  planId: number
  checklistId: number
  status: string
  statusLabel: string
  scoreGot: number
  scoreMax: number
  passRate: number | null
  summary: string | null
  checkerEmpNo: string | null
  checkerName: string | null
  checkedAt: string | null
  scores: QcCheckPlanScore[]
  issues: QcCheckPlanIssue[]
}

export interface QcCheckPlan {
  id: number
  planNo: string
  batchNo: string | null
  checklistId: number
  checklistCode: string | null
  checklistName: string | null
  title: string
  wardCode: string | null
  wardName?: string | null
  deptCode: string | null
  deptName?: string | null
  plannedDate: string
  assigneeEmpNo: string | null
  assigneeName: string | null
  status: string
  statusLabel: string
  remark: string | null
  createTime: string | null
  updateTime: string | null
  record?: QcCheckPlanRecord | null
}

export const PLAN_STATUS_OPTIONS = [
  { label: '待执行', value: 'PLANNED' },
  { label: '执行中', value: 'IN_PROGRESS' },
  { label: '已完成', value: 'DONE' },
  { label: '整改中', value: 'IMPROVING' },
  { label: '检查完成', value: 'CLOSED' },
  { label: '已取消', value: 'CANCELLED' },
]

export function listCheckPlans(status?: string | null): Promise<QcCheckPlan[]> {
  const q = status?.trim() ? `?status=${encodeURIComponent(status.trim())}` : ''
  return request<QcCheckPlan[]>(`/qc/check-plans${q}`)
}

export function getCheckPlan(id: number): Promise<QcCheckPlan> {
  return request<QcCheckPlan>(`/qc/check-plans/${id}`)
}
