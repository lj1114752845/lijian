import { request } from './http'

export type CheckEvidenceForm = {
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

export interface CheckIssueTodo {
  id: number
  planId: number
  planNo: string
  planTitle: string
  planStatus: string
  planStatusLabel: string
  recordId: number
  description: string
  severity: string
  severityLabel: string
  ownerEmpNo: string | null
  ownerName: string | null
  dueDate: string | null
  cureNo: string | null
  evidenceForms?: CheckEvidenceForm[]
  /** 结论码：-1 待整改 / 1 已完成 / 2 已取消 */
  status: number
  statusLabel: string
  wardCode: string | null
  wardName: string | null
  doneNote: string | null
  followupResult?: string | null
  followupResultLabel?: string | null
  followupNote?: string | null
}

export interface CheckScoreItem {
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

/** 责任人详情：问题 + 整改证据 + 同次检查打分 */
export interface CheckIssueDetail extends CheckIssueTodo {
  itemId?: number | null
  itemContent?: string | null
  doneAt?: string | null
  followupEmpNo?: string | null
  followupName?: string | null
  followupAt?: string | null
  scoreGot: number
  scoreMax: number
  passRate: number | null
  scores: CheckScoreItem[]
}

export interface CompleteCheckIssueBody {
  doneNote?: string | null
  evidenceKey?: string | null
  evidenceData?: Record<string, unknown> | null
}

/** 计划执行人：执行中自查项交证待办 */
export interface CheckItemTodo {
  id: number
  planId: number
  planNo: string
  planTitle: string
  planStatus: string
  planStatusLabel: string
  recordId: number
  itemId: number
  itemContent: string
  evidenceForms?: CheckEvidenceForm[]
  /** 结论码：-1 待整改 / 1 已完成 / 2 已取消；自查条目为 -1 待交证 / 1 已交证 */
  status: number
  statusLabel: string
  wardCode: string | null
  wardName: string | null
}

export function listMyCheckIssues(status?: number | null): Promise<CheckIssueTodo[]> {
  const q = status != null ? `?status=${status}` : ''
  return request<CheckIssueTodo[]>(`/qc/check-issues/mine${q}`)
}

export function listMyCheckScores(): Promise<CheckItemTodo[]> {
  return request<CheckItemTodo[]>('/qc/check-scores/mine')
}

export function getMyCheckIssue(issueId: number): Promise<CheckIssueDetail> {
  return request<CheckIssueDetail>(`/qc/check-issues/mine/${issueId}`)
}

export function completeMyCheckIssue(
  issueId: number,
  body: CompleteCheckIssueBody | string | null | undefined = {},
): Promise<null> {
  const payload: CompleteCheckIssueBody =
    typeof body === 'string' || body == null
      ? { doneNote: body ?? null }
      : body
  return request<null>(`/qc/check-issues/${issueId}/complete`, {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export function completeMyCheckScore(
  scoreId: number,
  body: CompleteCheckIssueBody = {},
): Promise<null> {
  return request<null>(`/qc/check-scores/${scoreId}/complete`, {
    method: 'POST',
    body: JSON.stringify({
      evidenceKey: body.evidenceKey ?? null,
      evidenceData: body.evidenceData ?? null,
      doneNote: body.doneNote ?? null,
    }),
  })
}
