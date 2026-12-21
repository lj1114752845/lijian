import type { KonvaSurface } from '../konvaSurface'
import { COLORS } from '../constant'
import { LabelTextNode } from '../layout/LabelTextNode'
import { LayoutNode } from '../layout/LayoutNode'
import { StackNode } from '../layout/StackNode'
import { TitleBlock } from '../layout/TitleBlock'

/**
 * 将已 place 的布局树绘制到 KonvaSurface（Title / Stack / LabelText）。
 * 未单独指定 fontFamily 时继承 surface.fontFamily（根节点全局字体）。
 */
export function paintLayoutTree(surface: KonvaSurface, root: LayoutNode): void {
  paintNode(surface, root)
}

function paintNode(surface: KonvaSurface, node: LayoutNode): void {
  if (node instanceof StackNode) {
    for (const child of node.children) paintNode(surface, child)
    return
  }
  if (node instanceof TitleBlock) {
    paintTitle(surface, node)
    return
  }
  if (node instanceof LabelTextNode) {
    paintLabelText(surface, node)
  }
}

function paintTitle(surface: KonvaSurface, node: TitleBlock): void {
  const box = node.layoutBox
  if (!box) return
  const family = node.fontFamily || surface.fontFamily
  surface.text(node.displayTitle, box.x + box.width / 2, box.y + box.height / 2, {
    align: 'center',
    size: node.fontSize,
    bold: node.bold,
    color: node.color || COLORS.text,
    fontFamily: family,
  })
}

function paintLabelText(surface: KonvaSurface, node: LabelTextNode): void {
  const box = node.layoutBox
  if (!box) return
  const cy = box.y + box.height / 2
  const family = node.fontFamily || surface.fontFamily
  let x = box.x
  if (node.label) {
    surface.text(node.label, x, cy, {
      size: node.fontSize,
      bold: node.boldLabel,
      color: node.resolvedLabelColor,
      fontFamily: family,
    })
    x += surface.measureWidth(node.label, node.fontSize, node.boldLabel, family)
  }
  if (node.text) {
    surface.text(node.text, x, cy, {
      size: node.fontSize,
      bold: node.boldText,
      color: node.resolvedTextColor,
      fontFamily: family,
    })
  }
}
