/**
 * KPI 周期键：周/月/季/年格式、默认键、下拉选项。
 */
import type { SelectOption } from 'naive-ui'
import type { QcKpiPeriodType } from '../../api/kpi'

export function currentYm(d = new Date()): string {
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}`
}

export function pad2(n: number): string {
  return `${n}`.padStart(2, '0')
}

/** ISO 周键 YYYY-Www（周一为一周起点）。 */
export function isoWeekKey(d = new Date()): string {
  const date = new Date(Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()))
  const day = date.getUTCDay() || 7
  date.setUTCDate(date.getUTCDate() + 4 - day)
  const yearStart = new Date(Date.UTC(date.getUTCFullYear(), 0, 1))
  const week = Math.ceil(((date.getTime() - yearStart.getTime()) / 86400000 + 1) / 7)
  return `${date.getUTCFullYear()}-W${pad2(week)}`
}

export function currentQuarterKey(d = new Date()): string {
  const q = Math.floor(d.getMonth() / 3) + 1
  return `${d.getFullYear()}-Q${q}`
}

export function defaultKeyForType(type: QcKpiPeriodType, d = new Date()): string {
  if (type === 'WEEK') return isoWeekKey(d)
  if (type === 'QUARTER') return currentQuarterKey(d)
  if (type === 'YEAR') return `${d.getFullYear()}`
  return currentYm(d)
}

export function keyPattern(type: QcKpiPeriodType): RegExp {
  if (type === 'WEEK') return /^\d{4}-W\d{2}$/
  if (type === 'QUARTER') return /^\d{4}-Q[1-4]$/
  if (type === 'YEAR') return /^\d{4}$/
  return /^\d{4}-\d{2}$/
}

export function keyFormatHint(type: QcKpiPeriodType): string {
  if (type === 'WEEK') return '周格式 YYYY-Www'
  if (type === 'QUARTER') return '季格式 YYYY-Qn'
  if (type === 'YEAR') return '年格式 YYYY'
  return '月格式 YYYY-MM'
}

export const periodTypeOptions: SelectOption[] = [
  { label: '按周', value: 'WEEK' },
  { label: '按月', value: 'MONTH' },
  { label: '按季', value: 'QUARTER' },
  { label: '按年', value: 'YEAR' },
]

/** 按粒度生成近期周期下拉（生成核算 / 列表筛选共用）。 */
export function buildPeriodKeyOptions(type: QcKpiPeriodType, d = new Date()): SelectOption[] {
  const opts: SelectOption[] = []
  if (type === 'WEEK') {
    for (let i = 0; i < 16; i++) {
      const x = new Date(d.getTime() - i * 7 * 86400000)
      const k = isoWeekKey(x)
      if (!opts.some((o) => o.value === k)) opts.push({ label: k, value: k })
    }
  } else if (type === 'QUARTER') {
    for (let i = 0; i < 8; i++) {
      const x = new Date(d.getFullYear(), d.getMonth() - i * 3, 1)
      const k = currentQuarterKey(x)
      if (!opts.some((o) => o.value === k)) opts.push({ label: k, value: k })
    }
  } else if (type === 'YEAR') {
    for (let i = 0; i < 5; i++) {
      const y = `${d.getFullYear() - i}`
      opts.push({ label: y, value: y })
    }
  } else {
    for (let i = 0; i < 12; i++) {
      const x = new Date(d.getFullYear(), d.getMonth() - i, 1)
      const ym = `${x.getFullYear()}-${pad2(x.getMonth() + 1)}`
      opts.push({ label: ym, value: ym })
    }
  }
  return opts
}
