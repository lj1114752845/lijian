import type { GridRect } from '../model/types'

export function rectsOverlap(a: GridRect, b: GridRect): boolean {
  return a.x < b.x + b.w && a.x + a.w > b.x && a.y < b.y + b.h && a.y + a.h > b.y
}

/** 与其它面板是否冲突（禁止重叠）；ignoreId 为当前面板 */
export function panelsCollide(
  candidate: GridRect,
  panels: Array<GridRect & { id: string }>,
  ignoreId: string,
): boolean {
  return panels.some((p) => p.id !== ignoreId && rectsOverlap(candidate, p))
}
