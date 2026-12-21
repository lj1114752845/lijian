/** 设计器/预览：1mm → CSS px（打印输出直接用 mm，不经此换算） */
export const LABEL_PX_PER_MM = 4

export function mmToPx(mm: number): number {
  return Math.round(mm * LABEL_PX_PER_MM * 100) / 100
}

export function pxToMm(px: number): number {
  return Math.round((px / LABEL_PX_PER_MM) * 100) / 100
}

export function clampMm(n: number, min: number, max: number): number {
  if (!Number.isFinite(n)) return min
  return Math.max(min, Math.min(max, n))
}
