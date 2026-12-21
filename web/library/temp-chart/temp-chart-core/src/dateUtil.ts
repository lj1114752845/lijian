import { TIME_SLOTS } from './constant'

export function parseDate(value: string | undefined): Date | null {
  if (!value) return null
  const match = value.trim().match(/^(\d{4})-(\d{1,2})-(\d{1,2})$/)
  if (!match) return null
  const y = Number(match[1])
  const m = Number(match[2])
  const d = Number(match[3])
  if (m < 1 || m > 12 || d < 1 || d > 31) return null
  const date = new Date(y, m - 1, d)
  // 拒绝 Date 溢出滚动（如 2026-02-30 → 3 月）
  if (
    Number.isNaN(date.getTime()) ||
    date.getFullYear() !== y ||
    date.getMonth() !== m - 1 ||
    date.getDate() !== d
  ) {
    return null
  }
  return date
}

/**
 * 时钟小时 → TIME_SLOTS 最近档（环形距离）。
 * 并列等距时取**先出现的档**（偏早，如 0 点 → 2 点档而非 22 点档）。
 */
export function hourToSlot(hour: number, slots: number[] = TIME_SLOTS): number {
  const h = ((Math.floor(hour) % 24) + 24) % 24
  let best = 0
  let bestDist = Infinity
  for (let i = 0; i < slots.length; i++) {
    const slotH = slots[i]!
    const d = Math.min(Math.abs(slotH - h), 24 - Math.abs(slotH - h))
    if (d < bestDist) {
      bestDist = d
      best = i
    }
  }
  return best
}

export function addDays(date: Date, days: number): Date {
  const result = new Date(date)
  result.setDate(result.getDate() + days)
  return result
}

export function formatDate(date: Date): string {
  const month = `${date.getMonth() + 1}`.padStart(2, '0')
  const day = `${date.getDate()}`.padStart(2, '0')
  return `${month}-${day}`
}
