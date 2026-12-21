export function formatYmd(d: Date): string {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

/** 规范化 defaultDays（兼容 JSON 里写成字符串 "14"） */
export function normalizeDefaultDays(raw: unknown, fallback = 7): number {
  const n = typeof raw === 'number' ? raw : typeof raw === 'string' ? Number(raw.trim()) : NaN
  if (!Number.isFinite(n) || n < 1) return fallback
  return Math.min(90, Math.floor(n))
}

export function defaultRangeValue(days: number): string {
  const n = normalizeDefaultDays(days, 7)
  const end = new Date()
  end.setHours(0, 0, 0, 0)
  const start = new Date(end)
  start.setDate(start.getDate() - (n - 1))
  return `${formatYmd(start)},${formatYmd(end)}`
}

/** 打包区间含首尾的天数；非法则 null */
export function rangeDayCount(packed: string | null | undefined): number | null {
  const parts = parseRangeValue(packed)
  if (!parts) return null
  const a = Date.parse(`${parts[0]}T00:00:00`)
  const b = Date.parse(`${parts[1]}T00:00:00`)
  if (Number.isNaN(a) || Number.isNaN(b) || b < a) return null
  return Math.floor((b - a) / 86_400_000) + 1
}

export function parseRangeValue(raw: string | null | undefined): [string, string] | null {
  const s = (raw ?? '').trim()
  if (!s) return null
  const parts = s.split(/[,，]/).map((x) => x.trim())
  if (parts.length < 2 || !parts[0] || !parts[1]) return null
  return [parts[0], parts[1]]
}

export function packRangeValue(start: string, end: string): string {
  return `${start},${end}`
}

/** dateRange 控件：主 key 存打包值，同时写出 keyStart / keyEnd 供 dataArgs 引用 */
export function applyDateRangeParams(
  out: Record<string, string>,
  key: string,
  packed: string,
): void {
  out[key] = packed
  const parts = parseRangeValue(packed)
  if (parts) {
    out[`${key}Start`] = parts[0]
    out[`${key}End`] = parts[1]
  } else {
    out[`${key}Start`] = ''
    out[`${key}End`] = ''
  }
}
