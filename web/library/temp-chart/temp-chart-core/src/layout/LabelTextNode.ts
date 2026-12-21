import type { LayoutConstraints } from './LayoutConstraints'
import { LayoutNode } from './LayoutNode'
import { Size } from './Size'
import { measureTextWidth } from '../konvaSurface'
import { COLORS } from '../constant'

/**
 * 「标签 + 文本」一行（如 姓名：张三）。常放在水平 Stack 内。
 */
export class LabelTextNode extends LayoutNode {
  label = ''
  text = ''
  fontSize = 12
  /** 整体默认色；可被 labelColor / textColor 覆盖 */
  color: string = COLORS.text
  labelColor = ''
  textColor = ''
  fontFamily = ''
  /** 标签是否加粗（值保持常规） */
  boldLabel = true
  boldText = false
  lineHeight = 0

  constructor(id: string) {
    super(id)
  }

  get resolvedLineHeight(): number {
    return this.lineHeight > 0 ? this.lineHeight : this.fontSize + 6
  }

  get resolvedLabelColor(): string {
    return this.labelColor || this.color || COLORS.text
  }

  get resolvedTextColor(): string {
    return this.textColor || this.color || COLORS.text
  }

  get displayText(): string {
    return `${this.label}${this.text}`
  }

  estimateTextWidth(): number {
    const family = this.fontFamily || undefined
    return (
      measureTextWidth(this.label, this.fontSize, this.boldLabel, family) +
      measureTextWidth(this.text, this.fontSize, this.boldText, family)
    )
  }

  override measure(constraints: LayoutConstraints): Size {
    const preferred = this.resolvePreferredSize(constraints)
    const h = preferred.height === 'auto' ? this.resolvedLineHeight : preferred.height
    const approx = this.estimateTextWidth()
    const w = preferred.width === 'auto' ? approx : preferred.width
    return new Size(Math.min(Math.max(w, 24), constraints.maxWidth), h)
  }
}
