/**
 * 二维尺寸（宽高）。
 */
export class Size {
  readonly width: number
  readonly height: number

  constructor(width: number, height: number) {
    this.width = Size.clamp(width)
    this.height = Size.clamp(height)
  }

  static zero(): Size {
    return new Size(0, 0)
  }

  private static clamp(n: number): number {
    if (!Number.isFinite(n) || n < 0) return 0
    return n
  }
}
