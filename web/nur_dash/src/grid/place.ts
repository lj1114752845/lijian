import { panelsCollide } from './collision'
import type { GridRect } from '../model/types'

/** 从左上扫描第一个可放下 w×h 的空位；满则 null */
export function findFreeSlot(
  panels: Array<GridRect & { id: string }>,
  w: number,
  h: number,
  cols: number,
  rows: number,
): { x: number; y: number } | null {
  if (w > cols || h > rows) return null
  for (let y = 0; y <= rows - h; y++) {
    for (let x = 0; x <= cols - w; x++) {
      const candidate = { x, y, w, h }
      if (!panelsCollide(candidate, panels, '')) {
        return { x, y }
      }
    }
  }
  return null
}
