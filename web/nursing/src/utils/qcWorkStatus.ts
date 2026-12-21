/**
 * 质控「措施 / 整改」结论码 / 展示。
 *
 * 与后端 `WorkStatus` 同一套：-1 未完成 / 1 已完成 / 2 已取消。
 * 覆盖三张表：不良事件整改措施、检查问题整改、高危风险措施。
 *
 * **不在这套里的**：不良事件单（DRAFT/…/CLOSED）、检查计划（PLANNED/…/CLOSED）、
 * 风险个案（ACTIVE/CLEARED/CANCELLED）、KPI 周期 —— 审批/流转语义，仍用字符串原码。
 */

export const QC_WORK_STATUS = {
  PENDING: -1,
  DONE: 1,
  CANCELLED: 2,
} as const

/** 检查整改 / 措施 状态标签配色（与码值解耦）。 */
export type QcWorkStatusTone = 'warning' | 'success' | 'error'

export function qcIssueStatusType(status: number | null | undefined): QcWorkStatusTone {
  if (status === QC_WORK_STATUS.DONE) return 'success'
  if (status === QC_WORK_STATUS.CANCELLED) return 'error'
  return 'warning'
}

export function qcMeasureStatusType(status: number | null | undefined): QcWorkStatusTone {
  if (status === QC_WORK_STATUS.DONE) return 'success'
  if (status === QC_WORK_STATUS.CANCELLED) return 'error'
  return 'warning'
}

/** 无后端 statusLabel 时的兜底文案（检查整改）。 */
export function qcIssueStatusText(status: number | null | undefined): string {
  if (status === QC_WORK_STATUS.DONE) return '已完成'
  if (status === QC_WORK_STATUS.CANCELLED) return '已取消'
  return '待整改'
}

/** 无后端 statusLabel 时的兜底文案（风险措施）。 */
export function qcMeasureStatusText(status: number | null | undefined): string {
  if (status === QC_WORK_STATUS.DONE) return '已完成'
  if (status === QC_WORK_STATUS.CANCELLED) return '已取消'
  return '待完成'
}

/** 只处理「未完成 / 已完成」两态的待办条目（-1 / 1）。 */
export function qcTodoIsActive(status: number | null | undefined): boolean {
  return status === QC_WORK_STATUS.PENDING || status === QC_WORK_STATUS.DONE
}
