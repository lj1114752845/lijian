/** 展示用时间：空值、非法值、Unix epoch（1970）一律显示为 —；按浏览器本地时区格式化。 */
export function formatDateTime(value: string | null | undefined): string {
  if (value == null || String(value).trim() === '') return '—'
  const ms = Date.parse(String(value))
  if (!Number.isFinite(ms) || ms <= 0) return '—'
  const d = new Date(ms)
  if (d.getUTCFullYear() <= 1970) return '—'
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

/**
 * 入院总时长文案（按日历日计，含入院当日：入院当天为第 1 天）。
 * endAt 缺省为当前时间（在院）；出院可用出院时间。
 */
export function formatStayDuration(
  admitAt: string | null | undefined,
  endAt?: string | Date | null,
): string {
  if (admitAt == null || String(admitAt).trim() === '') return ''
  const startMs = Date.parse(String(admitAt).includes('T') || String(admitAt).includes(' ')
    ? String(admitAt)
    : `${String(admitAt).trim()}T00:00:00`)
  if (!Number.isFinite(startMs) || startMs <= 0) return ''
  const start = new Date(startMs)
  if (start.getUTCFullYear() <= 1970) return ''

  const end =
    endAt instanceof Date
      ? endAt
      : endAt
        ? new Date(Date.parse(String(endAt)))
        : new Date()
  if (!Number.isFinite(end.getTime())) return ''

  const startDay = Date.UTC(start.getFullYear(), start.getMonth(), start.getDate())
  const endDay = Date.UTC(end.getFullYear(), end.getMonth(), end.getDate())
  const days = Math.floor((endDay - startDay) / 86400000) + 1
  if (days < 1) return '不足 1 天'
  if (days === 1) {
    const hours = Math.max(0, Math.floor((end.getTime() - start.getTime()) / 3600000))
    if (hours < 24 && String(admitAt).includes(':')) {
      return hours <= 0 ? '不足 1 小时' : `已住 ${hours} 小时`
    }
    return '住院第 1 天'
  }
  return `住院第 ${days} 天`
}

/** 「12床 张三」；缺床/名时用 fallback（如诊疗号）；皆空返回 '' */
export function formatPatientLabel(
  bedNo?: string | null,
  name?: string | null,
  fallback?: string | null,
): string {
  const bed = (bedNo ?? '').trim()
  const nm = (name ?? '').trim()
  const fb = (fallback ?? '').trim()
  return [bed ? `${bed}床` : '', nm || fb].filter(Boolean).join(' ')
}
