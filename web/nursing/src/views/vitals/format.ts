/**
 * 体温单展示格式化：时分补零、历史记录实际时分、最后更新时间。
 * 页面、录入记录弹窗共用，避免两处各写一份时间格式。
 */
import type { VitalGroup } from '../../api/vitals'

export function hourLabel(h: number): string {
  return String(((Math.floor(h) % 24) + 24) % 24).padStart(2, '0')
}

/**
 * 历史记录展示实际保存时分（HH:mm）。
 * 后端 `hour` 是按 2/6/10/14/18/22 归桶的档位（00:00 会归到前一日 22 档），不能代表录入时点。
 */
export function historyTimeLabel(g: VitalGroup): string {
  const t = Date.parse(g.recordTime || '')
  if (!Number.isFinite(t)) return g.hour != null ? `${hourLabel(g.hour)}:00` : ''
  const d = new Date(t)
  return `${hourLabel(d.getHours())}:${String(d.getMinutes()).padStart(2, '0')}`
}

/** 最后更新时间：本地 yyyy-MM-dd HH:mm */
export function formatLastUpdateTime(iso: string): string {
  if (!iso) return ''
  const t = Date.parse(iso)
  if (!Number.isFinite(t)) return iso
  const d = new Date(t)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}
