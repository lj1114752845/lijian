import { request } from './http'

export interface BloodBagItem {
  id: string
  transfusionId: string
  transfusionNo: string
  category: 'BLOOD'
  requestNo?: string | null
  cureNo: string
  patientId: string
  visitId?: string | null
  wardCode?: string | null
  bedNo?: string | null
  patientName?: string | null
  sex?: string | null
  ageText?: string | null
  transfusionStatus: string
  productSummary?: string | null
  totalVolume?: string | null
  transfusionStartedAt?: string | null
  transfusionEndedAt?: string | null
  bagNo: string
  donationCode?: string | null
  issueNo?: string | null
  outStoreNo?: string | null
  productCode?: string | null
  productName: string
  abo?: string | null
  rh?: string | null
  volumeText?: string | null
  expireAt?: string | null
  crossmatchResult?: string | null
  receptorAbo?: string | null
  receptorRh?: string | null
  /** 结论码：-1 未走完 / 1 已完成 / 2 未执行取消 / 3 执行中作废。 */
  status: number
  /** 环节（时间戳推导）：ISSUED / RECEIVED / STARTED / ENDED / RETURNED。 */
  stage: string
  currentAction?: string | null
  issueTime?: string | null
  receivedAt?: string | null
  startedAt?: string | null
  endedAt?: string | null
  returnedAt?: string | null
  nextAction?: string | null
  nextActionType?: string | null
  nextActionName?: string | null
  reactionFlag?: boolean
  beforeComplete?: Array<Record<string, unknown>> | null
  /** 当前待办步骤是否需要双人核对（START 由 START 步配置派生）。 */
  requireSecondCheck?: boolean
  /** 流程是否启用主链核血步骤（批量核血入口）。 */
  receiveEnabled?: boolean
  nextIntervalMinutes?: number | null
  nextSheetCode?: string | null
  /** 独立入口（ENTRY），如输血反应。 */
  entries?: Array<{
    action: string
    actionName: string
    sheetCode?: string | null
    sortNo?: number
  }>
  /** HIS 下发任务携带的计划输血时间。 */
  planTime?: string | null
}

export interface TransfusionInfo {
  id: string
  transfusionNo: string
  requestNo?: string | null
  cureNo: string
  patientId: string
  visitId?: string | null
  wardCode?: string | null
  bedNo?: string | null
  patientName?: string | null
  sex?: string | null
  ageText?: string | null
  productSummary?: string | null
  totalVolume?: string | null
  status: string
  category: 'BLOOD'
  flowVersion: number
  startedAt?: string | null
  endedAt?: string | null
  reactionFlag: boolean
}

export interface BloodCheckItem {
  id: string
  transfusionId: string
  bagId: string
  checkType: string
  /** 结论码：-1 待核对 / 1 已核对 / 5 未通过（可重做）/ 2 已取消。 */
  status: number
  cureNo: string
  patientId: string
  visitId?: string | null
  wardCode?: string | null
  title: string
  barcode?: string | null
  issueNo?: string | null
  checkBy?: string | null
  checkName?: string | null
  otherBy?: string | null
  otherName?: string | null
  checkTime?: string | null
  result?: string | null
  remark?: string | null
}

export interface BloodEventItem {
  id: string
  transfusionId: string
  bagId?: string | null
  category: 'BLOOD'
  action: string
  actionName: string
  eventAt: string
  operEmpNo?: string | null
  operName?: string | null
  otherEmpNo?: string | null
  otherName?: string | null
  payload?: Record<string, unknown> | null
  outboundStatus: 'SUCCESS' | 'LOCAL'
  requestId: string
}

export interface BloodFlowStepItem {
  id: string
  category: 'BLOOD'
  flowVersion: number
  action: string
  actionName: string
  stepType: string
  /** 独立入口：不参与主链推进。 */
  isEntry: boolean
  sortNo: number
  required: boolean
  enabled: boolean
  hisWriteback: boolean
  scan: Array<Record<string, unknown>>
  uiOptions?: Record<string, unknown> | null
}

export interface TransfusionDetail {
  transfusion: TransfusionInfo
  bags: BloodBagItem[]
  checks: BloodCheckItem[]
  events: BloodEventItem[]
  /** 启用或已执行但停用的主链候选；客户端按当前血袋事件过滤停用候选。 */
  flowSteps: BloodFlowStepItem[]
  /** 启用或已执行但停用的独立入口候选，不参与主链。 */
  entries?: BloodFlowStepItem[]
}

export function listTransfusions(params: {
  wardCode?: string
  cureNo?: string
  /** 按环节筛：ISSUED / RECEIVED / STARTED / ENDED / RETURNED。 */
  stage?: string
  /** true=仅我的管辖（责护=本人；无责护兜底可见） */
  myPatients?: boolean
}): Promise<BloodBagItem[]> {
  const q = new URLSearchParams()
  if (params.wardCode) q.set('wardCode', params.wardCode)
  if (params.cureNo) q.set('cureNo', params.cureNo)
  if (params.stage) q.set('stage', params.stage)
  if (params.myPatients) q.set('myPatients', 'true')
  return request<BloodBagItem[]>(`/blood/transfusions?${q}`)
}

export function getTransfusionDetail(id: string): Promise<TransfusionDetail> {
  return request<TransfusionDetail>(`/blood/transfusions/${encodeURIComponent(id)}`)
}

export function listBloodChecks(params: {
  wardCode?: string
  cureNo?: string
  /** 结论码：-1 待核对 / 1 已核对 / 5 未通过 / 2 已取消。 */
  status?: number
  checkType?: string
}): Promise<BloodCheckItem[]> {
  const q = new URLSearchParams()
  if (params.wardCode) q.set('wardCode', params.wardCode)
  if (params.cureNo) q.set('cureNo', params.cureNo)
  if (params.status !== undefined) q.set('status', String(params.status))
  if (params.checkType) q.set('checkType', params.checkType)
  return request<BloodCheckItem[]>(`/blood/checks?${q}`)
}
