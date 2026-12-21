import { request } from './http'
import type { CriticalValue } from './criticalValues'

export type { CriticalValue } from './criticalValues'

export interface LabItem {
  itemCode?: string | null
  itemName?: string | null
  resultValue?: string | null
  resultUnit?: string | null
  refRange?: string | null
  abnormalFlag?: string | null
}

export interface LabReport {
  reportId: string
  cureNo: string
  applyNo?: string | null
  reportTime?: string | null
  labDoctorName?: string | null
  sourceUrl?: string | null
  items: LabItem[]
}

export interface ExamReport {
  reportId: string
  cureNo: string
  applyNo?: string | null
  examCode?: string | null
  examName?: string | null
  findings?: string | null
  conclusion?: string | null
  reportTime?: string | null
  reportDoctorName?: string | null
  reportImageUrl?: string | null
  imageNo?: string | null
}

export interface LabExamBundle {
  labs: LabReport[]
  exams: ExamReport[]
  /** 危急值记录（只读）；签收仍由全局强制弹窗完成 */
  criticalValues: CriticalValue[]
}

export function fetchLabExam(cureNo: string): Promise<LabExamBundle> {
  return request(`/lab-exam?cureNo=${encodeURIComponent(cureNo)}`)
}

export interface HisOrderItem {
  hisOrderId: string
  comboId?: string | null
  comboSeq?: number | null
  recipeId?: string | null
  recipeSeq?: string | null
  orderClass: string
  orderStatus?: string | null
  itemName?: string | null
  dose?: string | null
  doseUnit?: string | null
  freqCode?: string | null
  freqName?: string | null
  routeName?: string | null
  startTime?: string | null
  orderTime?: string | null
  /** LONG 长期 / TEMP 临时 */
  longTempFlag?: string | null
  skinTestRequired?: boolean
  skinTestResult?: string | null
  reviewStatus?: string | null
  reviewTime?: string | null
  reviewerId?: string | null
  reviewerName?: string | null
		reviewRemark?: string | null
  reviewChanged?: boolean
  reviewPriorItem?: string | null
  applyNo?: string | null
  /** 申请展示态（adapter归一）：APPLIED/SCHEDULED/IN_PROGRESS/COMPLETED/CANCELLED */
  applyStatus?: string | null
  applyStatusRaw?: string | null
}

export interface ReviewOrderResult {
  hisOrderId: string
  reviewStatus: string
  outboundStatus: string
  outboundRequestId: string
  outboundError?: string | null
}

export function listOrders(cureNo: string): Promise<HisOrderItem[]> {
  return request(`/orders?cureNo=${encodeURIComponent(cureNo)}`)
}

export function reviewOrder(
  hisOrderId: string,
  payload: { result: 'APPROVED' | 'REJECTED'; remark?: string | null },
): Promise<ReviewOrderResult> {
  return request(`/orders/${encodeURIComponent(hisOrderId)}/review`, {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}
