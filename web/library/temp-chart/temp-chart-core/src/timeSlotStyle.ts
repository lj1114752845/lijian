import { COLORS } from './constant'

/** 时间行时刻字色模式 */
export type SlotColorMode = 'all-red' | 'day-night'

/** 昼夜分色时默认红笔时刻（夜班常用点） */
export const DEFAULT_RED_HOURS = [2, 18, 22] as const

export interface TimeAxisPaintOptions {
  slotColorMode?: SlotColorMode | string
  /** 逗号分隔或数字数组，如 "2,18,22" */
  redHours?: string | number[]
}

export function parseSlotColorMode(raw: unknown): SlotColorMode {
  return raw === 'all-red' ? 'all-red' : 'day-night'
}

export function parseRedHours(raw: unknown): number[] {
  if (Array.isArray(raw)) {
    return raw.map(Number).filter((n) => Number.isFinite(n))
  }
  if (typeof raw === 'string' && raw.trim()) {
    return raw
      .split(/[,，\s]+/)
      .map((s) => Number(s.trim()))
      .filter((n) => Number.isFinite(n))
  }
  return [...DEFAULT_RED_HOURS]
}

/** 解析时间行字色相关 props */
export function resolveTimeAxisPaintOptions(
  props?: Record<string, string | number | boolean> | null,
): Required<Pick<TimeAxisPaintOptions, 'slotColorMode'>> & { redHours: number[] } {
  return {
    slotColorMode: parseSlotColorMode(props?.slotColorMode),
    redHours: parseRedHours(props?.redHours),
  }
}

/** 某时刻数字的绘制颜色 */
export function resolveTimeSlotColor(
  hour: number,
  mode: SlotColorMode = 'day-night',
  redHours: readonly number[] = DEFAULT_RED_HOURS,
): string {
  if (mode === 'all-red') return COLORS.red
  return redHours.includes(hour) ? COLORS.red : COLORS.text
}
