import { inject, type InjectionKey, type Ref } from 'vue'

export interface BoardFilters {
  /** in = 在床；recent_out = 近期出院补录 */
  stayStatus: Ref<string>
  /** 出院区间 [startMs, endMs]，仅 recent_out */
  dischargedRange: Ref<[number, number] | null>
  keyword: Ref<string>
  viewMode: Ref<'grid' | 'list'>
  /** 底部页签：all / mine */
  footerTab: Ref<string>
  /** 各页签病人数（由床位板写入） */
  tabCounts: Ref<Record<string, number>>
  refreshKey: Ref<number>
}

export const boardFiltersKey: InjectionKey<BoardFilters> = Symbol('boardFilters')

export function injectBoardFilters() {
  const filters = inject(boardFiltersKey)
  if (!filters) {
    throw new Error('床位看板需要在主布局中打开')
  }
  return filters
}

/** 床位卡「近期出院」默认回看天数（含今天） */
export const RECENT_OUT_DAYS = 14

/** 默认近 14 天（含今天）：[today-13d, today] */
export function defaultDischargedRange(): [number, number] {
  const end = new Date()
  end.setHours(23, 59, 59, 999)
  const start = new Date(end)
  start.setDate(start.getDate() - (RECENT_OUT_DAYS - 1))
  start.setHours(0, 0, 0, 0)
  return [start.getTime(), end.getTime()]
}

export function formatDay(ms: number): string {
  const d = new Date(ms)
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}
