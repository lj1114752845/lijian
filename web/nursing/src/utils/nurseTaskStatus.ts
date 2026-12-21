/**
 * 护理任务结论码 / 列表桶 / 中文展示。
 *
 * 状态码与后端 `WorkStatus` 同一套：-1 未完成 / 1 已完成 / 2 未执行取消 / 4 已执行作废 / 5 未执行 / 6 无需执行。
 * **逾期不是状态码**：`status = -1 && dueTime < now` 才是「已超时」，
 * `status = 1 && completeTime > dueTime` 才是「超时完成」，都按时间字段实时算，刷新即更新。
 * 任务没有「在途」，所以 3（执行中作废）不会出现。
 */

export const NURSE_TASK_STATUS = {
  PENDING: -1,
  DONE: 1,
  CANCELLED: 2,
  DONE_CANCELLED: 4,
  SKIPPED: 5,
  NOT_REQUIRED: 6,
} as const

/** 列表桶：只认「有没有结论」，与存储码解耦。 */
export type NurseTaskStatusFilter = 'pending' | 'done' | 'cancelled' | 'noExec' | 'all'

/** 筛选项只做展示分组，不改任务 status。 */
export const NURSE_TASK_STATUS_TABS: { key: NurseTaskStatusFilter; label: string }[] = [
  { key: 'pending', label: '待办' },
  { key: 'done', label: '已完成' },
  { key: 'cancelled', label: '已取消/未执行' },
  { key: 'noExec', label: '无需执行' },
  { key: 'all', label: '全部' },
]

/** 状态标签配色（与码值解耦，避免 -1/1 混进 CSS 选择器）。 */
export type NurseTaskStatusTone = 'pending' | 'done' | 'cancelled' | 'skip' | 'warn'

/** 判逾期/超时完成所需的最小行字段。 */
export interface NurseTaskTimeRow {
  status?: number | null
  dueTime?: string | null
  completeTime?: string | null
}

function timeMs(raw: string | null | undefined): number {
  const text = (raw ?? '').trim()
  if (!text) return 0
  const ms = new Date(text).getTime()
  return Number.isNaN(ms) ? 0 : ms
}

export function isNurseTaskOverdue(row: NurseTaskTimeRow): boolean {
  if (row.status !== NURSE_TASK_STATUS.PENDING) return false
  const due = timeMs(row.dueTime)
  return due > 0 && due < Date.now()
}

export function isNurseTaskDoneLate(row: NurseTaskTimeRow): boolean {
  if (row.status !== NURSE_TASK_STATUS.DONE) return false
  const due = timeMs(row.dueTime)
  const done = timeMs(row.completeTime)
  return due > 0 && done > due
}

export function nurseTaskStatusLabel(status: number | null | undefined): string {
  switch (status) {
    case NURSE_TASK_STATUS.PENDING:
      return '待办'
    case NURSE_TASK_STATUS.DONE:
      return '已完成'
    case NURSE_TASK_STATUS.CANCELLED:
      return '已取消'
    case NURSE_TASK_STATUS.DONE_CANCELLED:
      return '已执行作废'
    case NURSE_TASK_STATUS.SKIPPED:
      return '未执行'
    case NURSE_TASK_STATUS.NOT_REQUIRED:
      return '无需执行'
    default:
      return status == null ? '—' : String(status)
  }
}

/**
 * 行尾状态角标：特殊情形（逾期/超时完成/无需执行/作废）一律标出；
 * 常规的待办/已完成/已取消只在「全部」页（[showPlainStatus]）标，避免待办页每行都挂角标。
 */
export function nurseTaskChip(
  row: NurseTaskTimeRow,
  showPlainStatus = false,
): { text: string; tone: NurseTaskStatusTone } | null {
  if (isNurseTaskOverdue(row)) return { text: '已超时', tone: 'warn' }
  if (isNurseTaskDoneLate(row)) return { text: '超时完成', tone: 'warn' }
  const status = row.status
  if (status === NURSE_TASK_STATUS.SKIPPED) return { text: '未执行', tone: 'skip' }
  if (status === NURSE_TASK_STATUS.NOT_REQUIRED) return { text: '无需执行', tone: 'skip' }
  if (status === NURSE_TASK_STATUS.DONE_CANCELLED) return { text: '已执行作废', tone: 'cancelled' }
  if (!showPlainStatus) return null
  const tone: NurseTaskStatusTone =
    status === NURSE_TASK_STATUS.DONE
      ? 'done'
      : status === NURSE_TASK_STATUS.CANCELLED
        ? 'cancelled'
        : 'pending'
  return { text: nurseTaskStatusLabel(status), tone }
}

/** 可点完成：只有未完成（逾期仍属未完成）。 */
export function canCompleteNurseTask(status: number | null | undefined): boolean {
  return status === NURSE_TASK_STATUS.PENDING
}

/** 无需执行任务在 plan_time 到点前仍进「待办」，到点后只在「无需执行/全部」可见。 */
function isNotRequiredPending(planTime: string | null | undefined, nowMs: number): boolean {
  if (!planTime) return false
  const t = new Date(planTime).getTime()
  return Number.isFinite(t) && t > nowMs
}

/**
 * 「待办」桶只含未完成与未到点的无需执行（6）；5 未执行是终态，归入「已取消/未执行」桶；
 * 「无需执行」桶为全部纯告知任务；「已取消」桶含取消/作废与未执行。
 */
export function matchNurseTaskStatusFilter(
  task: { status?: number | null; planTime?: string | null },
  filter: NurseTaskStatusFilter,
  nowMs: number = Date.now(),
): boolean {
  const status = task.status
  switch (filter) {
    case 'all':
      return true
    case 'pending':
      return (
        status === NURSE_TASK_STATUS.PENDING ||
        (status === NURSE_TASK_STATUS.NOT_REQUIRED && isNotRequiredPending(task.planTime, nowMs))
      )
    case 'done':
      return status === NURSE_TASK_STATUS.DONE
    case 'noExec':
      return status === NURSE_TASK_STATUS.NOT_REQUIRED
    case 'cancelled':
      return (
        status === NURSE_TASK_STATUS.CANCELLED ||
        status === NURSE_TASK_STATUS.DONE_CANCELLED ||
        status === NURSE_TASK_STATUS.SKIPPED
      )
  }
}
