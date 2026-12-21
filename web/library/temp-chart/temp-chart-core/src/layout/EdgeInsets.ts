/**
 * 四边距（margin / padding 共用）。
 */
export class EdgeInsets {
  readonly top: number
  readonly right: number
  readonly bottom: number
  readonly left: number

  constructor(top = 0, right = 0, bottom = 0, left = 0) {
    this.top = EdgeInsets.clamp(top)
    this.right = EdgeInsets.clamp(right)
    this.bottom = EdgeInsets.clamp(bottom)
    this.left = EdgeInsets.clamp(left)
  }

  static all(value: number): EdgeInsets {
    return new EdgeInsets(value, value, value, value)
  }

  static symmetric(vertical: number, horizontal: number): EdgeInsets {
    return new EdgeInsets(vertical, horizontal, vertical, horizontal)
  }

  static only(
    partial: Partial<Pick<EdgeInsets, 'top' | 'right' | 'bottom' | 'left'>>,
  ): EdgeInsets {
    return new EdgeInsets(
      partial.top ?? 0,
      partial.right ?? 0,
      partial.bottom ?? 0,
      partial.left ?? 0,
    )
  }

  get horizontal(): number {
    return this.left + this.right
  }

  get vertical(): number {
    return this.top + this.bottom
  }

  private static clamp(n: number): number {
    if (!Number.isFinite(n) || n < 0) return 0
    return n
  }
}
