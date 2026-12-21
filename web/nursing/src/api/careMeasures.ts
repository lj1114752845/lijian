import { request } from './http'

export interface CareMeasureItem {
  itemCode: string
  itemName: string
  /** 模板默认频次（仅 patrol） */
  freq?: string | null
  execType?: string
  /** 仅间隔措施的本就诊累计生成上限；null/-1=不限；ST 为 null */
  execLimit: number | null
  exists: boolean
  executed: boolean
  active: boolean
  activeFreq?: string | null
  activeExecLimit?: number | null
}

export interface CareMeasurePrompt {
  ruleCode: string
  tplCode: string
  tplName: string
  reason?: string | null
  items: CareMeasureItem[]
}

export interface ApplyCareMeasuresResult {
  planId?: string | null
  appliedItemCodes: string[]
}

export function applyCareMeasures(body: {
  patientId: string
  cureNo: string
  visitId?: string | null
  tplCode: string
  /** 勾选措施；频次/生成次数为空则后端用模板默认 */
  items: Array<{ itemCode: string; freq?: string | null; generateCount?: number | null }>
  sourceRuleCode?: string | null
  sourceRecordId?: string | null
  sourceSheetCode?: string | null
  reason?: string | null
}): Promise<ApplyCareMeasuresResult> {
  return request<ApplyCareMeasuresResult>('/care-measures/apply', {
    method: 'POST',
    body: JSON.stringify(body),
  })
}
