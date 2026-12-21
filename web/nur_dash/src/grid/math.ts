import type { GridRect } from '../model/types'

export interface CellMetrics {
  cols: number
  rows: number
  width: number
  height: number
  cellW: number
  cellH: number
  marginX: number
  marginY: number
}

export function measureCells(
  width: number,
  height: number,
  cols: number,
  rows: number,
  margin: [number, number],
): CellMetrics {
  const marginX = margin[0]
  const marginY = margin[1]
  const cellW = width / cols
  const cellH = height / rows
  return { cols, rows, width, height, cellW, cellH, marginX, marginY }
}

export function rectToStyle(rect: GridRect, m: CellMetrics): Record<string, string> {
  const left = rect.x * m.cellW + m.marginX
  const top = rect.y * m.cellH + m.marginY
  const width = Math.max(0, rect.w * m.cellW - m.marginX * 2)
  const height = Math.max(0, rect.h * m.cellH - m.marginY * 2)
  return {
    left: `${left}px`,
    top: `${top}px`,
    width: `${width}px`,
    height: `${height}px`,
  }
}

export function clampRect(
  rect: GridRect,
  cols: number,
  rows: number,
  minW: number,
  minH: number,
): GridRect {
  let w = Math.max(minW, Math.min(rect.w, cols))
  let h = Math.max(minH, Math.min(rect.h, rows))
  let x = Math.max(0, Math.min(rect.x, cols - w))
  let y = Math.max(0, Math.min(rect.y, rows - h))
  return { x, y, w, h }
}

export function pxToCell(px: number, cellSize: number): number {
  return Math.round(px / cellSize)
}
