import { request } from './http'

/** 危急值（唯一数据源 lmn_critical_value；HIS 入站 / 弹窗签收 / 检查检验记录共用）。 */
export interface CriticalValue {
  id: string
  /** HIS 危急值唯一号（幂等键） */
  criticalId: string
  /** LAB=检验 / EXAM=检查 */
  kind: string
  /** -1 待签收 / 1 已签收 / 2 未签收取消 / 4 已签收后作废 */
  status: number
  cureNo: string
  patientId: string
  visitId?: string | null
  wardCode?: string | null
  bedNo?: string | null
  patientName?: string | null
  /** 责护工号（弹窗归属：责护本人优先，无责护兜底病区全员） */
  dutyNurseEmpNo?: string | null
  itemCode?: string | null
  itemName?: string | null
  resultValue?: string | null
  resultUnit?: string | null
  criticalLevel?: string | null
  applyNo?: string | null
  notifyRemark?: string | null
  /** 报告时间（HIS reportTime） */
  reportTime?: string | null
  dueTime?: string | null
  signOffAt?: string | null
  signOffBy?: string | null
  signOffName?: string | null
  /** 报告到签收的分钟数；未签收为空 */
  responseMinutes?: number | null
  overdue?: boolean
}

/** 强制弹窗：当前护士在本病区应签收的开放危急值（责护=本人；无责护兜底全员）。 */
export function listCriticalAlerts(wardCode: string): Promise<CriticalValue[]> {
  return request<CriticalValue[]>(`/critical-values/alerts?wardCode=${encodeURIComponent(wardCode)}`)
}

/** 签收：仅开放态；已被他端签收或 HIS 作废返回 409。 */
export function signCriticalValue(id: string): Promise<{ id: string; status: number }> {
  return request<{ id: string; status: number }>(`/critical-values/${encodeURIComponent(id)}/sign`, {
    method: 'POST',
  })
}
