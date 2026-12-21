/**
 * 体温单时间换算：录入时点 → 记录时间串、同格精确定位。
 * 与页面共用同一实现，避免「保存写 +08:00、回查按本地」这类口径漂移。
 */
import type { TempSheetSlotDto } from '../../api/vitals'
import { timeOfDayFromText } from '../../sheet/tempChartHost'

/** 本地时间戳 → yyyy-MM-dd（业务日比较用） */
export function fmtDate(ts: number): string {
  const d = new Date(ts)
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

/** 业务日 + 时点 → 后端 recordTime（东八区显式偏移） */
export function recordTimeIso(date: string, hour: number, minute = 0): string {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date}T${pad(hour)}:${pad(minute)}:00+08:00`
}

/** 取指定分钟的唯一组；同格其它分钟不算（常规/24小时必须精确匹配整点）。 */
export function findSlotAtMinute(
  day: { slots?: TempSheetSlotDto[] } | undefined,
  hour: number,
  minute: number,
): TempSheetSlotDto | undefined {
  const target = hour * 60 + minute
  const rows = (day?.slots ?? []).filter((s) => {
    const t = timeOfDayFromText(s.recordedAt)
    if (t != null) return Math.round(t * 60) === target
    // 老数据无 recordedAt：仅在整点档回落按标签匹配
    return minute === 0 && s.hour === hour
  })
  return rows[0]
}
