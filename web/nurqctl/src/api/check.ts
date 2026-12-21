import { request } from './http'

export type CheckEvidenceReqItem = {
  name?: string
  requireNote?: boolean
  requirePhoto?: boolean
  requireVideo?: boolean
  requireFile?: boolean
}

export interface QcChecklistItem {
  id: number
  checklistId: number
  content: string
  itemRole: string
  itemRoleLabel: string
  maxScore: number
  required: boolean
  evidenceReqs?: CheckEvidenceReqItem[]
  sortOrder: number
}

export interface QcChecklist {
  id: number
  code: string
  name: string
  mode: string
  modeLabel: string
  standardRef: string | null
  description: string | null
  enabled: boolean
  itemCount: number
  items?: QcChecklistItem[] | null
  createTime: string | null
  updateTime: string | null
}

export interface QcCheckEvidenceForm {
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

export interface QcCheckScore {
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
  evidenceForms?: QcCheckEvidenceForm[]
}

export interface QcCheckIssue {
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
  evidenceForms?: QcCheckEvidenceForm[]
  /** 结论码：-1 待整改 / 1 已完成 / 2 已取消 */
  status?: number
  statusLabel?: string
  doneNote?: string | null
  doneAt?: string | null
  followupResult?: string | null
  followupResultLabel?: string | null
  followupNote?: string | null
  followupEmpNo?: string | null
  followupName?: string | null
  followupAt?: string | null
}

export const ISSUE_FOLLOWUP_OPTIONS = [
  { label: '有效', value: 'EFFECTIVE', type: 'success' as const },
  { label: '无效', value: 'INEFFECTIVE', type: 'error' as const },
]

export interface QcCheckRecord {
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
  scores: QcCheckScore[]
  issues: QcCheckIssue[]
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
  record?: QcCheckRecord | null
}

export interface CreateQcCheckPlanResult {
  batchNo: string
  planIds: number[]
}

export interface StartQcCheckResult {
  batchNo: string | null
  startedPlanIds: number[]
  skippedPlanIds: number[]
}

export const CHECKLIST_MODE_OPTIONS = [
  { label: '检查', value: 'INSPECT' },
  { label: '自查', value: 'SELF' },
  { label: '检查与自查', value: 'MIXED' },
]

export const ITEM_ROLE_OPTIONS = [
  { label: '检查项', value: 'INSPECT' },
  { label: '自查项', value: 'SELF' },
]

export const PLAN_STATUS_OPTIONS = [
  { label: '待执行', value: 'PLANNED' },
  { label: '执行中', value: 'IN_PROGRESS' },
  { label: '已完成', value: 'DONE' },
  { label: '整改中', value: 'IMPROVING' },
  { label: '检查完成', value: 'CLOSED' },
  { label: '已取消', value: 'CANCELLED' },
]

export const SCORE_RESULT_OPTIONS = [
  { label: '合格', value: 'PASS' },
  { label: '不合格', value: 'FAIL' },
  { label: '不适用', value: 'NA' },
]

export const ISSUE_SEVERITY_OPTIONS = [
  { label: '一般', value: 'MINOR' },
  { label: '较重', value: 'MAJOR' },
  { label: '严重', value: 'CRITICAL' },
]

export type SaveChecklistItemBody = {
  id?: number | null
  content: string
  itemRole?: string | null
  maxScore?: number
  required?: boolean
  evidenceReqs?: CheckEvidenceReqItem[]
  sortOrder?: number
}

export type SaveChecklistBody = {
  code: string
  name: string
  mode: string
  standardRef?: string | null
  description?: string | null
  enabled?: boolean
  items: SaveChecklistItemBody[]
}

export function listChecklists(enabledOnly?: boolean): Promise<QcChecklist[]> {
  const q =
    enabledOnly === undefined ? '' : `?enabledOnly=${enabledOnly ? 'true' : 'false'}`
  return request<QcChecklist[]>(`/qc/checklists${q}`)
}

export function getChecklist(id: number): Promise<QcChecklist> {
  return request<QcChecklist>(`/qc/checklists/${id}`)
}

export function createChecklist(body: SaveChecklistBody): Promise<number> {
  return request<number>('/qc/checklists', { method: 'POST', body: JSON.stringify(body) })
}

export function updateChecklist(id: number, body: SaveChecklistBody): Promise<null> {
  return request<null>(`/qc/checklists/${id}`, { method: 'PUT', body: JSON.stringify(body) })
}

export function deleteChecklist(id: number): Promise<null> {
  return request<null>(`/qc/checklists/${id}`, { method: 'DELETE' })
}

export function listCheckPlans(status?: string | null): Promise<QcCheckPlan[]> {
  const q = status?.trim() ? `?status=${encodeURIComponent(status.trim())}` : ''
  return request<QcCheckPlan[]>(`/qc/check-plans${q}`)
}

export function getCheckPlan(id: number): Promise<QcCheckPlan> {
  return request<QcCheckPlan>(`/qc/check-plans/${id}`)
}

export interface QcCheckPlanTarget {
  wardCode: string
  assigneeEmpNo: string
  assigneeName: string
}

export function createCheckPlan(body: {
  checklistId: number
  title: string
  plannedDate: string
  targets: QcCheckPlanTarget[]
  remark?: string | null
}): Promise<CreateQcCheckPlanResult> {
  return request<CreateQcCheckPlanResult>('/qc/check-plans', {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export interface QcCheckAssigneeTplItem {
  wardCode: string
  wardName?: string | null
  assigneeEmpNo: string
  assigneeName: string
  sortOrder: number
}

export interface QcCheckAssigneeTpl {
  id: number
  name: string
  remark: string | null
  itemCount: number
  items?: QcCheckAssigneeTplItem[]
  createTime: string | null
  updateTime: string | null
}

export function listCheckAssigneeTpls(): Promise<QcCheckAssigneeTpl[]> {
  return request<QcCheckAssigneeTpl[]>('/qc/check-assignee-tpls')
}

export function getCheckAssigneeTpl(id: number): Promise<QcCheckAssigneeTpl> {
  return request<QcCheckAssigneeTpl>(`/qc/check-assignee-tpls/${id}`)
}

export function createCheckAssigneeTpl(body: {
  name: string
  remark?: string | null
  items: Array<{
    wardCode: string
    assigneeEmpNo: string
    assigneeName: string
    sortOrder?: number
  }>
}): Promise<number> {
  return request<number>('/qc/check-assignee-tpls', {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function updateCheckAssigneeTpl(
  id: number,
  body: {
    name: string
    remark?: string | null
    items: Array<{
      wardCode: string
      assigneeEmpNo: string
      assigneeName: string
      sortOrder?: number
    }>
  },
): Promise<null> {
  return request<null>(`/qc/check-assignee-tpls/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}

export function deleteCheckAssigneeTpl(id: number): Promise<null> {
  return request<null>(`/qc/check-assignee-tpls/${id}`, { method: 'DELETE' })
}

export function updateCheckPlan(
  id: number,
  body: {
    checklistId: number
    title: string
    wardCode?: string | null
    deptCode?: string | null
    plannedDate: string
    assigneeEmpNo?: string | null
    assigneeName?: string | null
    remark?: string | null
  },
): Promise<null> {
  return request<null>(`/qc/check-plans/${id}`, { method: 'PUT', body: JSON.stringify(body) })
}

export function startCheckPlan(
  id: number,
  body: { notifyAssignee?: boolean } = {},
): Promise<StartQcCheckResult> {
  return request<StartQcCheckResult>(`/qc/check-plans/${id}/start`, {
    method: 'POST',
    body: JSON.stringify({ notifyAssignee: !!body.notifyAssignee }),
  })
}

export function startCheckBatch(body: {
  batchNo: string
  notifyAssignee?: boolean
}): Promise<StartQcCheckResult> {
  return request<StartQcCheckResult>('/qc/check-plans/batches/start', {
    method: 'POST',
    body: JSON.stringify({
      batchNo: body.batchNo,
      notifyAssignee: !!body.notifyAssignee,
    }),
  })
}

export function cancelCheckPlan(id: number): Promise<null> {
  return request<null>(`/qc/check-plans/${id}/cancel`, { method: 'POST', body: '{}' })
}

export type SaveCheckIssueBody = {
  id?: number | null
  itemId?: number | null
  description: string
  severity?: string
  ownerEmpNo?: string | null
  ownerName?: string | null
  dueDate?: string | null
  cureNo?: string | null
  evidenceReqs?: CheckEvidenceReqItem[]
}

export type SaveCheckScoreBody = {
  itemId: number
  result?: string | null
  remark?: string | null
  evidenceDataByKey?: Record<string, Record<string, unknown>> | null
}

export function saveCheckRecord(
  planId: number,
  body: {
    summary?: string | null
    scores: SaveCheckScoreBody[]
    issues: SaveCheckIssueBody[]
  },
): Promise<null> {
  return request<null>(`/qc/check-plans/${planId}/record`, {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}

/** 质控端交单条证据（立即落库，不依赖整单保存）。 */
export function saveCheckScoreEvidence(
  planId: number,
  scoreId: number,
  body: { evidenceKey: string; evidenceData: Record<string, unknown> },
): Promise<null> {
  return request<null>(`/qc/check-plans/${planId}/scores/${scoreId}/evidence`, {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function submitCheckRecord(
  planId: number,
  body: {
    summary?: string | null
    scores: SaveCheckScoreBody[]
    issues: SaveCheckIssueBody[]
  },
): Promise<null> {
  return request<null>(`/qc/check-plans/${planId}/submit`, {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function closeCheckPlan(planId: number): Promise<null> {
  return request<null>(`/qc/check-plans/${planId}/close`, { method: 'POST', body: '{}' })
}

/** 整改中新增问题 */
export function createCheckIssue(
  planId: number,
  body: SaveCheckIssueBody,
): Promise<{ id: number }> {
  return request<{ id: number }>(`/qc/check-plans/${planId}/issues`, {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

/** 整改中删除待整改问题 */
export function deleteCheckIssue(planId: number, issueId: number): Promise<null> {
  return request<null>(`/qc/check-plans/${planId}/issues/${issueId}`, {
    method: 'DELETE',
  })
}

export function assignCheckIssue(
  planId: number,
  issueId: number,
  body: {
    ownerEmpNo: string
    ownerName: string
    dueDate?: string | null
    cureNo?: string | null
    evidenceReqs?: CheckEvidenceReqItem[]
  },
): Promise<null> {
  return request<null>(`/qc/check-plans/${planId}/issues/${issueId}/assign`, {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}

export function completeCheckIssue(
  planId: number,
  issueId: number,
  doneNote?: string | null,
): Promise<null> {
  return request<null>(`/qc/check-plans/${planId}/issues/${issueId}/complete`, {
    method: 'POST',
    body: JSON.stringify({ doneNote: doneNote ?? null }),
  })
}

export function followupCheckIssue(
  planId: number,
  issueId: number,
  result: string,
  note?: string | null,
): Promise<null> {
  return request<null>(`/qc/check-plans/${planId}/issues/${issueId}/followup`, {
    method: 'POST',
    body: JSON.stringify({ result, note: note ?? null }),
  })
}

