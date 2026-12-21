import { request } from './http'

/** 对齐临床任务列：执行状态/计划时间/执行内容/用法/频次/执行人 */
export interface TaskScanStep {
  op: string
  label: string
  expect: string
  scope?: string | null
  expectedValue?: string | null
}

export interface NurseTaskItem {
  id: string
  /** 所属护理措施 lmn_care_item.id；非措施任务为空 */
  careItemId?: string | null
  taskType: string
  title: string
  content?: string | null
  usageText?: string | null
  freq?: string | null
  /** 长临 LONG|TEMP */
  longTempFlag?: string | null
  /** 加急/ST 等优先级码 */
  priorityCode?: string | null
  /**
   * 结论码（与后端 `WorkStatus` 同一套）：-1 未完成 / 1 已完成 / 2 未执行取消 /
   * 4 已执行作废 / 5 未执行（拒药挂起）/ 6 无需执行。逾期看 dueTime，超时完成看 completeTime，
   * 见 utils/nurseTaskStatus。
   */
  status: -1 | 1 | 2 | 3 | 4 | 5 | 6
  patientId: string
  visitId?: string | null
  cureNo: string
  /** 病区级任务锚点（无就诊号时） */
  wardCode?: string | null
  bedNo?: string | null
  patientName?: string | null
  planTime?: string | null
  dueTime?: string | null
  assigneeEmpNo?: string | null
  assigneeName?: string | null
  executorEmpNo?: string | null
  executorName?: string | null
  sourceType?: string | null
  sourceRefId?: string | null
  sourceEvent?: string | null
  sourceRecordId?: string | null
  sheetCode?: string | null
  /** 任务业务载荷；sheet 常见 hisOrderId / execPlanId / itemName */
  payload?: Record<string, unknown> | null
  beforeComplete?: TaskScanStep[] | null
  completeTime?: string | null
  completeName?: string | null
  createTime?: string | null
  createName?: string | null
  /** 取消等终态事件时间（列表排序） */
  updateTime?: string | null
  /** 列表置顶：1=待办（status=-1），0=其余；与库列 list_open 一致 */
  listOpen?: number | null
  /** 列表时间锚点（倒序）；与库列 list_rank_time 一致 */
  listRankTime?: string | null
}

/** cureNo 按病人；wardCode 按病区；taskType / sourceType 可选；myPatients 仅责护病人 */
export function listNurseTasks(params: {
  cureNo?: string
  wardCode?: string
  status?: number
  sourceType?: string
  taskType?: string
  myPatients?: boolean
}): Promise<NurseTaskItem[]> {
  const q = new URLSearchParams()
  if (params.cureNo) q.set('cureNo', params.cureNo)
  if (params.wardCode) q.set('wardCode', params.wardCode)
  if (params.status != null) q.set('status', String(params.status))
  if (params.sourceType) q.set('sourceType', params.sourceType)
  if (params.taskType) q.set('taskType', params.taskType)
  if (params.myPatients) q.set('myPatients', 'true')
  return request<NurseTaskItem[]>(`/nurse-tasks?${q}`)
}

/** 完成任务；PC WEB 仅护理交证路径会调用，床旁执行仍拒。 */
export function completeNurseTask(
  id: string,
  body?: {
    proofs?: { expect: string; value: string }[]
    evidenceKey?: string | null
    evidenceData?: Record<string, unknown> | string | null
  },
): Promise<{ id: string; completed?: boolean }> {
  return request<{ id: string; completed?: boolean }>(`/nurse-tasks/${encodeURIComponent(id)}/complete`, {
    method: 'POST',
    body: body ? JSON.stringify(body) : undefined,
  })
}
