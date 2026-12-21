import type { KonvaSurface } from '../konvaSurface'

export function drawCrossSymbol(
  svg: KonvaSurface,
  x: number,
  y: number,
  r: number,
  color: string,
): void {
  const k = r * 0.72
  svg.line(x - k, y - k, x + k, y + k, color, 1.5)
  svg.line(x - k, y + k, x + k, y - k, color, 1.5)
}

export function drawDotSymbol(
  svg: KonvaSurface,
  x: number,
  y: number,
  r: number,
  color: string,
): void {
  svg.circle(x, y, r * 0.78, color, 'none', 0)
}

export function drawCircleSymbol(
  svg: KonvaSurface,
  x: number,
  y: number,
  r: number,
  color: string,
  lineWidth = 1.5,
): void {
  svg.circle(x, y, r * 0.78, 'none', color, lineWidth)
}

export function drawArrow(
  svg: KonvaSurface,
  x: number,
  y: number,
  length: number,
  downward: boolean,
  color: string,
): void {
  const dir = downward ? 1 : -1
  const endY = y + dir * length
  svg.line(x, y + dir * 2, x, endY, color, 1.2)
  svg.line(x - 2.5, endY - dir * 3, x, endY, color, 1.2)
  svg.line(x + 2.5, endY - dir * 3, x, endY, color, 1.2)
}

export function drawVerticalLabel(
  svg: KonvaSurface,
  text: string,
  x: number,
  topY: number,
  color: string,
  size = 9,
): void {
  const step = size + 2
  Array.from(text).forEach((char, index) => {
    svg.text(char, x, topY + index * step + step / 2, {
      align: 'center',
      color,
      size,
    })
  })
}
