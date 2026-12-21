/**
 * 体征录入页的「演示填充」：仅开发环境（isDev）生效，**只填草稿、不写库**。
 * 独立成文件的目的是把演示逻辑与业务链隔离，避免和保存/校验混在一起；
 * 演示能力本身保留，不做删除。
 */
import type { Ref } from 'vue'
import type { VitalDayItem } from '../../api/vitals'
import { dayChartKey, daySuggestOptions, dayWidget } from './dayItemHelpers'

export interface SlotDraft {
  slotStatus: string | null
  temperature: number | null
  temperature2: number | null
  tempRoute: string | null
  pulse: number | null
  respiration: number | null
  heartRate: number | null
  painScore: number | null
  sbp: number | null
  dbp: number | null
}

export interface DayDraft {
  values: Record<string, string>
  value1: Record<string, string>
}

export interface MetricBound {
  min?: number
  max?: number
}

export interface DemoFillContext {
  /** 仅 DEV 为 true；false 时直接返回（生产不会触发） */
  isDev: boolean
  chartEnabled: (code: string) => boolean
  metricBound: (code: string) => MetricBound
  extraItems: ReadonlyArray<{ code: string }>
  dayItems: ReadonlyArray<VitalDayItem>
  slotForm: Ref<SlotDraft>
  extraForm: Ref<Record<string, string>>
  dayForm: Ref<DayDraft>
  notify: { success: (msg: string) => void; warning: (msg: string) => void }
}

function randInt(min: number, max: number): number {
  return Math.floor(Math.random() * (max - min + 1)) + min
}

function randDecimal(min: number, max: number, precision: number): number {
  const n = min + Math.random() * (max - min)
  const f = 10 ** precision
  return Math.round(n * f) / f
}

function clamped(ctx: DemoFillContext, code: string, value: number): number {
  const b = ctx.metricBound(code)
  let v = value
  if (b.min != null && v < b.min) v = b.min
  if (b.max != null && v > b.max) v = b.max
  return v
}

/** 开发环境：填入合理范围体征草稿（不写库） */
export function fillDemoVitals(ctx: DemoFillContext): void {
  if (!ctx.isDev) return
  const { chartEnabled, slotForm, extraForm, extraItems, notify } = ctx
  const pulse = clamped(ctx, 'pulse', randInt(62, 88))
  const hr = clamped(ctx, 'hr', pulse + randInt(0, 8))
  const sbp = clamped(ctx, 'bp', randInt(108, 132))
  const dbp = clamped(ctx, 'bp', randInt(68, Math.min(86, sbp - 20)))
  slotForm.value = {
    slotStatus: 'none',
    temperature: chartEnabled('temp') ? clamped(ctx, 'temp', randDecimal(36.3, 37.1, 1)) : null,
    temperature2: null,
    tempRoute: 'axillary',
    pulse: chartEnabled('pulse') ? pulse : null,
    respiration: chartEnabled('resp') ? clamped(ctx, 'resp', randInt(14, 20)) : null,
    heartRate: chartEnabled('hr') ? hr : null,
    painScore: chartEnabled('pain') ? clamped(ctx, 'pain', randInt(0, 3)) : null,
    sbp: chartEnabled('bp') ? sbp : null,
    dbp: chartEnabled('bp') ? dbp : null,
  }
  const extras: Record<string, string> = {}
  for (const item of extraItems) {
    const b = ctx.metricBound(item.code)
    if (b.min != null && b.max != null) {
      extras[item.code] = String(clamped(ctx, item.code, randInt(Math.ceil(b.min), Math.floor(b.max))))
    } else {
      extras[item.code] = String(randInt(90, 99))
    }
  }
  extraForm.value = extras
  notify.success('已填充体征演示数据（未保存）')
}

/** 开发环境：按日项目目录填入合理范围草稿（不写库） */
export function fillDemoDay(ctx: DemoFillContext): void {
  if (!ctx.isDev) return
  const { dayItems, dayForm, notify } = ctx
  if (!dayItems.length) {
    notify.warning('未配置日项目，无法填充')
    return
  }
  const values: Record<string, string> = { ...dayForm.value.values }
  const value1: Record<string, string> = { ...dayForm.value.value1 }
  for (const item of dayItems) {
    const key = dayChartKey(item)
    const widget = dayWidget(item)
    const source = String(item.source || '').toUpperCase()
    if (source === 'ALLERGY') {
      values[item.code] = '否认药物过敏'
      continue
    }
    if (widget === 'SUGGEST') {
      const opts = daySuggestOptions(item)
      const pick =
        opts.find((o) => o.value === '1') ??
        opts.find((o) => /^\d+$/.test(o.value)) ??
        opts[0]
      values[item.code] = pick?.value ?? '1'
      continue
    }
    if (widget === 'TEXT') {
      if (key === 'allergy') values[item.code] = '否认药物过敏'
      else if (!values[item.code]?.trim()) values[item.code] = '—'
      continue
    }
    // NUMBER
    let n: number | null = null
    switch (key) {
      case 'weight':
        n = clamped(ctx, 'weight', randDecimal(52, 78, 1))
        break
      case 'height':
        n = clamped(ctx, 'height', randInt(158, 176))
        break
      case 'intake':
        n = clamped(ctx, 'intake', randInt(1500, 2400))
        break
      case 'output':
        n = clamped(ctx, 'output', randInt(1200, 2200))
        break
      case 'urine':
        n = clamped(ctx, 'urine', randInt(800, 1800))
        break
      case 'drainage':
        n = clamped(ctx, 'drainage', randInt(0, 120))
        break
      default: {
        const b = ctx.metricBound(key)
        if (b.min != null && b.max != null) {
          const lo = Math.max(b.min, Math.min(b.max, b.min + (b.max - b.min) * 0.2))
          const hi = Math.min(b.max, Math.max(lo, b.min + (b.max - b.min) * 0.6))
          n = randInt(Math.round(lo), Math.round(hi))
        } else {
          n = randInt(1, 10)
        }
      }
    }
    if (n != null) values[item.code] = String(n)
  }
  dayForm.value = { values, value1 }
  notify.success('已填充日项目演示数据（未保存）')
}
