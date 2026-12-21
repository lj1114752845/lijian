import {
  GRID_WIDTH,
  LAYOUT,
  PULSE_MAX,
  PULSE_MIN,
  SLOT_MINOR_COUNT,
  TEMP_MAX,
  TEMP_MIN,
  TEMP_MINOR_PER_MAJOR,
  TIME_SLOTS,
  GRID_HEIGHT,
} from './constant'
import { pageWidthOf, type PageInsets, resolvePageInsets } from './pageInsets'

export type { PageInsets }
export { resolvePageInsets, pageWidthOf, PAGE_CONTENT_WIDTH } from './pageInsets'

export const MINOR_W = LAYOUT.minorCellWidth
export const MINOR_H = LAYOUT.minorCellHeight
export const SLOT_W = SLOT_MINOR_COUNT * MINOR_W
export const DAY_W = TIME_SLOTS.length * SLOT_W
/** 脉搏+体温刻度列，兼作眉栏/底表项目名列 */
export const LABEL_COL_W = LAYOUT.axisPulseWidth + LAYOUT.axisTempWidth
export const RESPIRATION_ROW_H = 18

/**
 * 列几何 + 各 band 纵向锚点。
 * X/列宽由 createSheetGeometry 按页左边距固定；Y 由树游标经 bindBandY 注入。
 * `padding` = 左边距（表格/轴起点）。
 */
export interface SheetGeometry {
  pageWidth: number
  padding: number
  labelColW: number
  gridX0: number
  gridX1: number
  dayW: number
  slotW: number
  minorW: number
  minorH: number
  dayMetaY: number
  timeAxisY: number
  gridY0: number
  gridHeight: number
  respirationRowY: number
  painRowY: number
  bottomY: number
  totalHeight: number
}

/** 仅列几何；Y 锚点初始为 0，绘制时用 bindBandY 绑定 */
export function createSheetGeometry(insets?: PageInsets | null): SheetGeometry {
  const pad = insets ?? resolvePageInsets(null)
  const gridX0 = pad.left + LABEL_COL_W
  const gridX1 = gridX0 + GRID_WIDTH
  return {
    pageWidth: pageWidthOf(pad),
    padding: pad.left,
    labelColW: LABEL_COL_W,
    gridX0,
    gridX1,
    dayW: DAY_W,
    slotW: SLOT_W,
    minorW: MINOR_W,
    minorH: MINOR_H,
    dayMetaY: 0,
    timeAxisY: 0,
    gridY0: 0,
    gridHeight: GRID_HEIGHT,
    respirationRowY: 0,
    painRowY: 0,
    bottomY: 0,
    totalHeight: 0,
  }
}

/** 列几何模板：把当前绘制游标 Y 绑定到各 band 字段，供积木按自身字段取用 */
export function bindBandY(template: SheetGeometry, y: number): SheetGeometry {
  return {
    ...template,
    dayMetaY: y,
    timeAxisY: y,
    gridY0: y,
    respirationRowY: y,
    painRowY: y,
    bottomY: y,
    gridHeight: GRID_HEIGHT,
  }
}

export function slotCenterX(g: SheetGeometry, dayIndex: number, slot: number): number {
  return g.gridX0 + (dayIndex * TIME_SLOTS.length + slot) * g.slotW + g.slotW / 2
}

/** 一天内真实时刻（0–24，含分钟小数）→ x；0 为当天左边界，24 为右边界。 */
export function timeOfDayX(g: SheetGeometry, dayIndex: number, timeOfDay: number): number {
  const t = Math.min(Math.max(timeOfDay, 0), 24)
  return g.gridX0 + (dayIndex * TIME_SLOTS.length + t / 4) * g.slotW
}

/** 记录横坐标：有真实时刻按时间轴落点，否则回落到格中心。 */
export function recordX(
  g: SheetGeometry,
  record: { dayIndex: number; slot: number; timeOfDay?: number },
): number {
  if (record.timeOfDay != null && Number.isFinite(record.timeOfDay)) {
    return timeOfDayX(g, record.dayIndex, record.timeOfDay)
  }
  return slotCenterX(g, record.dayIndex, record.slot)
}

export function temperatureY(g: SheetGeometry, temperature: number): number {
  return g.gridY0 + (TEMP_MAX - temperature) * TEMP_MINOR_PER_MAJOR * g.minorH
}

export function pulseY(g: SheetGeometry, pulse: number): number {
  // 与体温轴共用 minor 行数：(TEMP_MAX-TEMP_MIN)*TEMP_MINOR_PER_MAJOR
  const minorRows = (TEMP_MAX - TEMP_MIN) * TEMP_MINOR_PER_MAJOR
  const perMinor = (PULSE_MAX - PULSE_MIN) / minorRows
  return g.gridY0 + ((PULSE_MAX - pulse) / perMinor) * g.minorH
}

/** 疼痛评分点纵坐标：0 在底、10 在顶（与刻度线同一公式） */
export function painY(rowY: number, rowH: number, pain: number): number {
  const p = Math.min(Math.max(pain, 0), 10)
  return rowY + (1 - p / 10) * rowH
}
