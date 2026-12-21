/**
 * 日项目（VitalDayItem）的纯映射：chartKey / widget / 建议项。
 * 不持有状态，调用方传入当前目录。从 VitalsView.vue 抽出。
 */
import type { VitalDayItem } from '../../api/vitals'
import { stoolSuggestOptions } from './options'

/** 画布键：优先配置 chartKey，其次 code */
export function dayChartKey(item: VitalDayItem): string {
  const k = String(item.chartKey || '').trim().toLowerCase()
  return k || item.code.toLowerCase()
}

/** 渲染控件类型：配置优先；未配时按 chartKey 猜（大便=点选，过敏=文本，其余数值） */
export function dayWidget(item: VitalDayItem): string {
  const w = String(item.widget || '').toUpperCase()
  if (w) return w
  const key = dayChartKey(item)
  if (key === 'stool') return 'SUGGEST'
  if (key === 'allergy') return 'TEXT'
  return 'NUMBER'
}

/** 建议项：配置优先，其次大便内置选项 */
export function daySuggestOptions(item: VitalDayItem): { label: string; value: string }[] {
  const fromCfg = item.suggestOptions?.filter((s) => String(s).trim()) ?? []
  if (fromCfg.length) {
    return fromCfg.map((s) => ({ label: s, value: s }))
  }
  if (dayChartKey(item) === 'stool') return stoolSuggestOptions
  return []
}

/** 按画布键找日项目（先 chartKey 后 code） */
export function findDayItemByChartKey(items: VitalDayItem[], key: string): VitalDayItem | undefined {
  const k = key.toLowerCase()
  return items.find((i) => dayChartKey(i) === k) || items.find((i) => i.code.toLowerCase() === k)
}
