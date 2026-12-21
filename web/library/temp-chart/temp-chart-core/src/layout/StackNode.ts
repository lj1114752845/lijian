import { Box } from './Box'
import { EdgeInsets } from './EdgeInsets'
import {
  CrossAlign,
  LayoutDirection,
  MainAlign,
  type CrossAlign as CrossAlignType,
  type LayoutDirection as LayoutDirectionType,
  type MainAlign as MainAlignType,
} from './LayoutDirection'
import { LayoutConstraints } from './LayoutConstraints'
import { LayoutNode } from './LayoutNode'
import { Size } from './Size'

/**
 * 流式容器：水平或垂直排列子 {@link LayoutNode}。
 * 自 temp-sheet StackNode 迁入，供体温单组件化组装。
 */
export class StackNode extends LayoutNode {
  direction: LayoutDirectionType
  gap: number
  padding: EdgeInsets
  crossAlign: CrossAlignType
  mainAlign: MainAlignType

  private readonly _children: LayoutNode[] = []
  private _childSizes: Size[] = []

  constructor(id: string, direction: LayoutDirectionType = LayoutDirection.Vertical) {
    super(id)
    this.direction = direction
    this.gap = 0
    this.padding = EdgeInsets.all(0)
    this.crossAlign = CrossAlign.Start
    this.mainAlign = MainAlign.Start
  }

  get children(): readonly LayoutNode[] {
    return this._children
  }

  addChild(child: LayoutNode): this {
    this._children.push(child)
    this.invalidateLayout()
    return this
  }

  addChildren(children: LayoutNode[]): this {
    for (const c of children) this._children.push(c)
    this.invalidateLayout()
    return this
  }

  withGap(gap: number): this {
    this.gap = gap < 0 ? 0 : gap
    return this
  }

  withPadding(padding: EdgeInsets): this {
    this.padding = padding
    return this
  }

  withCrossAlign(align: CrossAlignType): this {
    this.crossAlign = align
    return this
  }

  withMainAlign(align: MainAlignType): this {
    this.mainAlign = align
    return this
  }

  override measure(constraints: LayoutConstraints): Size {
    const preferred = this.resolvePreferredSize(constraints)
    const contentMaxW =
      (preferred.width === 'auto' ? constraints.maxWidth : preferred.width) -
      this.padding.horizontal
    const contentMaxH =
      (preferred.height === 'auto' ? constraints.maxHeight : preferred.height) -
      this.padding.vertical

    const innerConstraints = new LayoutConstraints(
      Math.max(0, contentMaxW),
      Math.max(0, contentMaxH),
    )

    this._childSizes = []
    let mainSum = 0
    let crossMax = 0
    const n = this._children.length

    for (let i = 0; i < n; i++) {
      const child = this._children[i]!
      const childConstraints = this.childConstraints(innerConstraints, child)
      const size = child.measure(childConstraints)
      this._childSizes.push(size)

      const margin = child.margin
      if (this.direction === LayoutDirection.Vertical) {
        mainSum += size.height + margin.vertical
        crossMax = Math.max(crossMax, size.width + margin.horizontal)
      } else {
        mainSum += size.width + margin.horizontal
        crossMax = Math.max(crossMax, size.height + margin.vertical)
      }
    }

    if (n > 1) mainSum += this.gap * (n - 1)

    let width: number
    let height: number
    if (this.direction === LayoutDirection.Vertical) {
      width =
        preferred.width === 'auto' ? crossMax + this.padding.horizontal : preferred.width
      height =
        preferred.height === 'auto' ? mainSum + this.padding.vertical : preferred.height
    } else {
      width =
        preferred.width === 'auto' ? mainSum + this.padding.horizontal : preferred.width
      height =
        preferred.height === 'auto' ? crossMax + this.padding.vertical : preferred.height
    }

    width = Math.min(width, constraints.maxWidth)
    if (Number.isFinite(constraints.maxHeight)) {
      height = Math.min(height, constraints.maxHeight)
    }

    return new Size(width, height)
  }

  protected override onPlace(box: Box): void {
    const contentX = box.x + this.padding.left
    const contentY = box.y + this.padding.top
    const contentW = Math.max(0, box.width - this.padding.horizontal)
    const contentH = Math.max(0, box.height - this.padding.vertical)

    const n = this._children.length
    if (n === 0) return

    if (this._childSizes.length !== n) {
      this.measure(new LayoutConstraints(contentW, contentH))
    }

    const mainTotal = this.mainOccupied()
    const freeMain =
      (this.direction === LayoutDirection.Vertical ? contentH : contentW) - mainTotal

    let mainCursor = this.mainStartOffset(freeMain)
    const between =
      this.mainAlign === MainAlign.SpaceBetween && n > 1
        ? Math.max(0, freeMain) / (n - 1)
        : 0

    for (let i = 0; i < n; i++) {
      const child = this._children[i]!
      const size = this._childSizes[i]!
      const m = child.margin

      let childW = size.width
      let childH = size.height

      if (this.direction === LayoutDirection.Vertical) {
        if (this.crossAlign === CrossAlign.Stretch) {
          childW = Math.max(0, contentW - m.horizontal)
        }
        const cross = this.crossOffset(contentW, childW, m.horizontal)
        child.place(
          new Box(contentX + m.left + cross, contentY + mainCursor + m.top, childW, childH),
        )
        mainCursor += childH + m.vertical + this.gap + between
      } else {
        if (this.crossAlign === CrossAlign.Stretch) {
          childH = Math.max(0, contentH - m.vertical)
        }
        const cross = this.crossOffset(contentH, childH, m.vertical)
        child.place(
          new Box(contentX + mainCursor + m.left, contentY + m.top + cross, childW, childH),
        )
        mainCursor += childW + m.horizontal + this.gap + between
      }
    }
  }

  private childConstraints(inner: LayoutConstraints, child: LayoutNode): LayoutConstraints {
    return new LayoutConstraints(
      Math.max(0, inner.maxWidth - child.margin.horizontal),
      Math.max(0, inner.maxHeight - child.margin.vertical),
    )
  }

  private mainOccupied(): number {
    let sum = 0
    const n = this._children.length
    for (let i = 0; i < n; i++) {
      const size = this._childSizes[i]!
      const m = this._children[i]!.margin
      if (this.direction === LayoutDirection.Vertical) {
        sum += size.height + m.vertical
      } else {
        sum += size.width + m.horizontal
      }
    }
    if (n > 1) sum += this.gap * (n - 1)
    return sum
  }

  private mainStartOffset(freeMain: number): number {
    if (freeMain <= 0) return 0
    switch (this.mainAlign) {
      case MainAlign.Center:
        return freeMain / 2
      case MainAlign.End:
        return freeMain
      default:
        return 0
    }
  }

  private crossOffset(contentCross: number, childCross: number, marginCross: number): number {
    const free = contentCross - childCross - marginCross
    if (free <= 0) return 0
    switch (this.crossAlign) {
      case CrossAlign.Center:
        return free / 2
      case CrossAlign.End:
        return free
      default:
        return 0
    }
  }
}
