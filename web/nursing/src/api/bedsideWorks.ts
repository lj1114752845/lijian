import { request } from './http'

/** 床旁流程步骤；详情仅返回启用项或已执行但停用的历史项。 */
export interface BedsideFlowStepItem {
  category: string
  action: string
  actionName: string
  stepType: string
  isEntry: boolean
  sortNo: number
  enabled: boolean
  hisWriteback: boolean
  uiOptions?: Record<string, unknown> | null
}

/** 步骤执行事件（时间轴）。 */
export interface BedsideEventItem {
  id: string
  category: string
  action: string
  actionName: string
  eventAt: string
  operName?: string | null
  otherName?: string | null
  payload?: Record<string, unknown> | null
  outboundStatus?: 'SUCCESS' | 'LOCAL' | null
}

/** 独立入口（不推进主链）。 */
export interface BedsideEntryItem {
  action: string
  actionName: string
  sheetCode?: string | null
  sortNo: number
  enabled: boolean
}

/** 床旁作业只读详情（执行仍走 PDA）。 */
export interface BedsideWorkDetail {
  id: string
  category: string
  status: number
  currentAction?: string | null
  nextAction?: string | null
  nextActionName?: string | null
  cureNo: string
  wardCode?: string | null
  title: string
  barcode?: string | null
  entries: BedsideEntryItem[]
  events: BedsideEventItem[]
  flowSteps: BedsideFlowStepItem[]
  planTime?: string | null
  dueTime?: string | null
  overdue: boolean
  overdueMinutes: number
  startedAt?: string | null
  endedAt?: string | null
}

export function getBedsideWorkDetail(id: string): Promise<BedsideWorkDetail> {
  return request<BedsideWorkDetail>(`/bedside/works/${encodeURIComponent(id)}`)
}
