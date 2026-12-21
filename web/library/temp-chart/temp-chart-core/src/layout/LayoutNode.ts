import { Box } from './Box'
import { EdgeInsets } from './EdgeInsets'
import type { LayoutConstraints } from './LayoutConstraints'
import { Size } from './Size'

/**
 * 可参与流式布局的节点基类：measure → place → 渲染读取 layoutBox。
 */
export abstract class LayoutNode {
  readonly id: string
  margin: EdgeInsets
  width: number | 'auto' | `${number}%`
  height: number | 'auto' | `${number}%`
  private _layoutBox: Box | null = null

  protected constructor(id: string) {
    this.id = id
    this.margin = EdgeInsets.all(0)
    this.width = 'auto'
    this.height = 'auto'
  }

  get layoutBox(): Box | null {
    return this._layoutBox
  }

  abstract measure(constraints: LayoutConstraints): Size

  place(box: Box): void {
    this._layoutBox = box
    this.onPlace(box)
  }

  protected onPlace(_box: Box): void {
    /* no-op */
  }

  invalidateLayout(): void {
    this._layoutBox = null
  }

  protected resolvePreferredSize(constraints: LayoutConstraints): {
    width: number | 'auto'
    height: number | 'auto'
  } {
    return {
      width: constraints.resolveLength(this.width, 'width'),
      height: constraints.resolveLength(this.height, 'height'),
    }
  }

  withMargin(margin: EdgeInsets): this {
    this.margin = margin
    return this
  }

  withSize(
    width: number | 'auto' | `${number}%`,
    height: number | 'auto' | `${number}%`,
  ): this {
    this.width = width
    this.height = height
    return this
  }
}
