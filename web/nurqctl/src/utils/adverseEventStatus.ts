/** 不良事件单状态 → NTag type（仅事件态，不含措施 OPEN/DONE） */
export type AdverseEventTagType = 'default' | 'info' | 'success' | 'warning' | 'error'

export function adverseEventStatusType(status: string): AdverseEventTagType {
  if (status === 'CLOSED') return 'success'
  if (status === 'RETURNED') return 'error'
  if (status === 'SUBMITTED' || status === 'IMPROVING') return 'warning'
  if (status === 'ANALYZING') return 'info'
  return 'default'
}
