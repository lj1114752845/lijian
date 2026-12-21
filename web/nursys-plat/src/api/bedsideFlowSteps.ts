import { request } from './http'

/** 扫码项：与库 scan_json 元素同构。 */
export interface BedsideScanStep {
  op?: string
  label: string
  expect: string
  scope?: string
}

/** 平台：床旁流程步骤（/api/bedside/flow-steps）。 */
export interface BedsideFlowStep {
  id: string
  category: string
  flowVersion: number
  action: string
  actionName: string
  /** EXEC 执行 / TOUR 巡视 / RECORD 文书 */
  stepType: string
  /** 独立入口：不参与主链推进，由页面按钮单独触发（EXEC/TOUR 可完成，RECORD 随文书归档完成） */
  isEntry: boolean
  sortNo: number
  required: boolean
  enabled: boolean
  scan: BedsideScanStep[]
  uiOptions: Record<string, unknown>
  /** 执行前是否必须取得 HIS 明确 ACK。 */
  hisWriteback: boolean
  name: string | null
  remark: string | null
  updateTime: string | null
}

export interface BedsideFlowStepUpsert {
  /** 传 id 按行更新（可改动作编码）；不传按 category + flowVersion + action 新增。 */
  id?: string
  category: string
  flowVersion: number
  action: string
  actionName: string
  stepType: string
  isEntry: boolean
  sortNo: number
  required: boolean
  enabled: boolean
  scan?: BedsideScanStep[]
  uiOptions?: Record<string, unknown>
  hisWriteback: boolean
  name?: string | null
  remark?: string | null
}

/** 流程 = 床旁作业类别。 */
export const BEDSIDE_FLOW_OPTIONS = [
  { label: '口服用药', value: 'MED_ORAL' },
  { label: '注射用药', value: 'MED_INJECT' },
  { label: '输液', value: 'INFUSION' },
  { label: '皮试', value: 'SKIN' },
  { label: '标本采集', value: 'SPECIMEN' },
  { label: '护理治疗', value: 'CARE_OP' },
  { label: '护理治疗·器具', value: 'CARE_OP_SCAN' },
] as const

export const STEP_TYPE_OPTIONS = [
  { label: '执行（必过业务校验）', value: 'EXEC' },
  { label: '巡视（带满时长闸门）', value: 'TOUR' },
  { label: '文书（打开文书填写）', value: 'RECORD' },
] as const

export const SCAN_EXPECT_OPTIONS = [
  { label: '床号 pat.bedNo', value: 'pat.bedNo' },
  { label: '腕带/诊疗号 pat.cureNo', value: 'pat.cureNo' },
  { label: '病案号 pat.medicalRecordNo', value: 'pat.medicalRecordNo' },
  { label: '药品/试管条码 plan.barcode', value: 'plan.barcode' },
] as const

export function listBedsideFlowSteps(params?: {
  category?: string
  flowVersion?: number
}): Promise<BedsideFlowStep[]> {
  const q = new URLSearchParams()
  if (params?.category) q.set('category', params.category)
  if (params?.flowVersion != null) q.set('flowVersion', String(params.flowVersion))
  const qs = q.toString()
  return request<BedsideFlowStep[]>(`/bedside/flow-steps${qs ? `?${qs}` : ''}`)
}

export function upsertBedsideFlowStep(body: BedsideFlowStepUpsert): Promise<BedsideFlowStep> {
  return request<BedsideFlowStep>('/bedside/flow-steps', {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function deleteBedsideFlowStep(id: string): Promise<null> {
  return request<null>(`/bedside/flow-steps/${encodeURIComponent(id)}`, { method: 'DELETE' })
}
