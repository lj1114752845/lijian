/** 本地日历日 yyyy-MM-dd（与计划检查日字符串比较）。 */
export function todayYmd(): string {
  const d = new Date()
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

/** 待执行且计划检查日已过 → 逾期未开 */
export function isOverdueUnstarted(status: string, plannedDate: string | null | undefined): boolean {
  const day = (plannedDate || '').trim().slice(0, 10)
  return status === 'PLANNED' && day.length === 10 && day < todayYmd()
}

/** 今天早于计划检查日 → 提前开始 */
export function isEarlyStart(plannedDate: string | null | undefined): boolean {
  const day = (plannedDate || '').trim().slice(0, 10)
  return day.length === 10 && day > todayYmd()
}
