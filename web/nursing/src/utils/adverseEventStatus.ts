/** 不良事件单状态 → NTag type（仅事件态；措施走结论码 {@link qcMeasureStatusType}） */
import { qcMeasureStatusType } from './qcWorkStatus'

export type AdverseEventTagType = 'default' | 'info' | 'success' | 'warning' | 'error'

export function adverseEventStatusType(status: string): AdverseEventTagType {
  if (status === 'CLOSED') return 'success'
  if (status === 'RETURNED') return 'error'
  if (status === 'SUBMITTED' || status === 'IMPROVING') return 'warning'
  if (status === 'ANALYZING') return 'info'
  return 'default'
}

/** 措施/动作状态（结论码 -1/1/2）→ NTag type */
export function adverseActionStatusType(status: number): AdverseEventTagType {
  return qcMeasureStatusType(status)
}
