/**
 * 质控「措施 / 整改」结论码，与后端 `WorkStatus` 同源：-1 未完成 / 1 已完成 / 2 已取消。
 *
 * 覆盖三张表：不良事件整改措施、检查问题整改、高危风险措施。
 * **不在这套里的**：不良事件单、检查计划/记录、风险个案、KPI 周期（审批流转语义，保留字符串原码）。
 */

export const QC_WORK_STATUS = {
  PENDING: -1,
  DONE: 1,
  CANCELLED: 2,
} as const

export type QcWorkStatusTone = 'default' | 'success' | 'warning' | 'error'

/** 检查问题 / 整改措施标签配色。 */
export function qcWorkStatusType(status: number | null | undefined): QcWorkStatusTone {
  if (status === QC_WORK_STATUS.DONE) return 'success'
  if (status === QC_WORK_STATUS.CANCELLED) return 'default'
  return 'warning'
}

/** 结论码 → 文案（后端已下发 statusLabel，这里只做兜底）。 */
export function qcWorkStatusText(status: number | null | undefined, pendingText = '未完成'): string {
  if (status === QC_WORK_STATUS.DONE) return '已完成'
  if (status === QC_WORK_STATUS.CANCELLED) return '已取消'
  return pendingText
}

/** 只处理「未完成 / 已完成」两态的行（-1 / 1）。 */
export function qcWorkIsActive(status: number | null | undefined): boolean {
  return status === QC_WORK_STATUS.PENDING || status === QC_WORK_STATUS.DONE
}
