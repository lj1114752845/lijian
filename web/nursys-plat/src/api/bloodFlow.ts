import { request } from './http'

export interface BloodFlowStep {
  id: string
  category: string
  flowVersion: number
  action: string
  actionName: string
  stepType: string
  /** 独立入口：不参与主链推进，由页面按钮单独触发（可与文书/执行类型组合）。 */
  isEntry: boolean
  sortNo: number
  required: boolean
  enabled: boolean
  /** true=执行前必须取得 HIS 明确 ACK；false=只记 LOCAL。 */
  hisWriteback: boolean
  scan: Array<Record<string, unknown>>
  uiOptions?: Record<string, unknown> | null
}

export function listBloodFlowSteps(category = 'BLOOD', flowVersion = 1): Promise<BloodFlowStep[]> {
  const q = new URLSearchParams({ category, flowVersion: String(flowVersion) })
  return request<BloodFlowStep[]>(`/blood/flow-steps?${q}`)
}

export function upsertBloodFlowStep(body: {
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
  hisWriteback: boolean
  scan: Array<Record<string, unknown>>
  uiOptions?: Record<string, unknown> | null
}): Promise<BloodFlowStep> {
  return request<BloodFlowStep>('/blood/flow-steps', {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function deleteBloodFlowStep(id: string): Promise<boolean> {
  return request<boolean>(`/blood/flow-steps/${encodeURIComponent(id)}`, { method: 'DELETE' })
}
