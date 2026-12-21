import type { LabelLayout, LabelRow } from '../types/labelLayout'

/** ISO A4 竖向 */
export const A4_WIDTH_MM = 210
export const A4_HEIGHT_MM = 297
/** 页边距 */
export const A4_MARGIN_MM = 5
/** 卡片间距（裁剪留白） */
export const A4_GAP_MM = 4

/** 一行一个，或逗号/顿号/分号/空白分隔 */
export function parseBedNos(raw: string): string[] {
  const parts = raw
    .split(/[\n\r,，;；、\t ]+/)
    .map((s) => s.trim())
    .filter(Boolean)
  return parts
}

export function bedNosToRows(bedNos: string[]): LabelRow[] {
  return bedNos.map((bedNo) => ({ bedNo }))
}

export type A4Grid = {
  cols: number
  rows: number
  perPage: number
  marginMm: number
  gapMm: number
}

/** 按卡片尺寸 + 间距计算 A4 可排几列几行 */
export function calcA4Grid(
  layout: LabelLayout,
  marginMm = A4_MARGIN_MM,
  gapMm = A4_GAP_MM,
): A4Grid {
  const usableW = Math.max(layout.widthMm, A4_WIDTH_MM - 2 * marginMm)
  const usableH = Math.max(layout.heightMm, A4_HEIGHT_MM - 2 * marginMm)
  const stepW = layout.widthMm + gapMm
  const stepH = layout.heightMm + gapMm
  // 末格无右侧/下方 gap：cols = floor((usable + gap) / step)
  const cols = Math.max(1, Math.floor((usableW + gapMm) / stepW))
  const rows = Math.max(1, Math.floor((usableH + gapMm) / stepH))
  return { cols, rows, perPage: cols * rows, marginMm, gapMm }
}

export function paginateRows<T>(items: T[], perPage: number): T[][] {
  if (perPage <= 0) return [items]
  const pages: T[][] = []
  for (let i = 0; i < items.length; i += perPage) {
    pages.push(items.slice(i, i + perPage))
  }
  return pages.length ? pages : [[]]
}
