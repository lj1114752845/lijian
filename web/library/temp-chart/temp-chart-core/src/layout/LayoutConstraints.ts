import type { Size } from './Size'

/**
 * 父容器传给子节点的测量约束。
 */
export class LayoutConstraints {
  readonly maxWidth: number
  readonly maxHeight: number

  constructor(maxWidth: number, maxHeight: number = Number.POSITIVE_INFINITY) {
    this.maxWidth = maxWidth < 0 ? 0 : maxWidth
    this.maxHeight = maxHeight < 0 ? 0 : maxHeight
  }

  resolveLength(
    value: number | 'auto' | `${number}%` | undefined,
    axis: 'width' | 'height',
  ): number | 'auto' {
    if (value === undefined || value === 'auto') return 'auto'
    if (typeof value === 'number') return value
    const m = /^(\d+(?:\.\d+)?)%$/.exec(value)
    if (!m) return 'auto'
    const pct = Number(m[1]) / 100
    const base = axis === 'width' ? this.maxWidth : this.maxHeight
    if (!Number.isFinite(base)) return 'auto'
    return base * pct
  }

  tighten(size: Size): LayoutConstraints {
    return new LayoutConstraints(
      Math.min(this.maxWidth, size.width),
      Math.min(this.maxHeight, size.height),
    )
  }
}
