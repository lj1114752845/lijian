import type { LayoutConstraints } from './LayoutConstraints'
import { LayoutNode } from './LayoutNode'
import { Size } from './Size'
import { COLORS } from '../constant'

/**
 * 体温单标题块（居中大字）。
 */
export class TitleBlock extends LayoutNode {
  title = '体温单'
  fontSize = 16
  color: string = COLORS.text
  bold = true
  fontFamily = ''
  /** 中文标题是否字间加空格 */
  spaced = true

  constructor(id = 'title') {
    super(id)
  }

  /** 中文标题字间加空格，贴近经典文书样式 */
  get displayTitle(): string {
    const t = this.title.trim() || '体温单'
    if (!this.spaced) return t
    return /^[\u4e00-\u9fa5]+$/.test(t) ? t.split('').join(' ') : t
  }

  override measure(constraints: LayoutConstraints): Size {
    const preferred = this.resolvePreferredSize(constraints)
    const width = preferred.width === 'auto' ? constraints.maxWidth : preferred.width
    const height = preferred.height === 'auto' ? this.fontSize + 20 : preferred.height
    return new Size(
      Math.min(width, constraints.maxWidth),
      Number.isFinite(constraints.maxHeight)
        ? Math.min(height, constraints.maxHeight)
        : height,
    )
  }
}
