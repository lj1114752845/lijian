/**
 * 轴对齐矩形（布局放置结果）。坐标系与 Canvas / Konva 一致。
 */
export class Box {
  readonly x: number
  readonly y: number
  readonly width: number
  readonly height: number

  constructor(x: number, y: number, width: number, height: number) {
    this.x = x
    this.y = y
    this.width = width < 0 ? 0 : width
    this.height = height < 0 ? 0 : height
  }

  get right(): number {
    return this.x + this.width
  }

  get bottom(): number {
    return this.y + this.height
  }

  offset(dx: number, dy: number): Box {
    return new Box(this.x + dx, this.y + dy, this.width, this.height)
  }
}
