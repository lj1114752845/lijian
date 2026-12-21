/** 本地日历日工具：避免 toISOString 按 UTC 序列化导致本地日期偏一天。 */

/** 把时间戳/Date 按本地时区格式化为 yyyy-MM-dd。 */
export function formatYmd(value: number | Date): string {
  const d = value instanceof Date ? value : new Date(value)
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

/** 当前本地日历日 yyyy-MM-dd。 */
export function todayYmd(): string {
  return formatYmd(new Date())
}