import {
  GRID_HEIGHT,
  LAYOUT,
} from './constant'
import {
  measureSheetTableHeight,
  resolveVisibleTableRows,
  rowHeightMulOf,
  tableBaseRowHeight,
} from './sheetTable'
import { Box } from './layout/Box'
import {
  RESPIRATION_ROW_H,
  pageWidthOf,
  resolvePageInsets,
} from './geometry'
import {
  resolveBlockMargin,
  textRowContentHeight,
  titleContentHeight,
} from './blockMargin'
import type { LayoutStructureNode } from './structure'
import type { ITemperatureChartData } from './types'

function gapOf(node: LayoutStructureNode): number {
  const g = node.props?.gap
  return typeof g === 'number' && g >= 0 ? g : 0
}

/** 无 data 时按配置行估高（全部视为可见） */
function configuredTableHeight(node: LayoutStructureNode): number {
  const base = tableBaseRowHeight(node.props)
  const rows = (node.children ?? []).filter((c) => c.type === 'tableRow')
  if (rows.length === 0) return 0
  return rows.reduce((sum, r) => sum + base * rowHeightMulOf(r.props), 0)
}

function tableHeight(
  node: LayoutStructureNode,
  data?: ITemperatureChartData | null,
): number {
  if (data) return measureSheetTableHeight(node, data)
  return configuredTableHeight(node)
}

/** 内容高（不含外边距） */
function contentHeight(
  node: LayoutStructureNode,
  data?: ITemperatureChartData | null,
): number {
  switch (node.type) {
    case 'page':
    case 'vstack':
    case 'vitalSection': {
      const children = node.children ?? []
      const gap = gapOf(node)
      let h = 0
      for (let i = 0; i < children.length; i++) {
        h += nodeHeight(children[i]!, data)
        if (i < children.length - 1) h += gap
      }
      return h
    }
    case 'hstack':
    case 'labelText':
      return textRowContentHeight(node)
    case 'title':
      return titleContentHeight(node.props)
    case 'table':
      return tableHeight(node, data)
    case 'tableRow':
      return 0
    case 'timeAxis':
      return LAYOUT.headerRowHeight
    case 'chart':
      return GRID_HEIGHT
    case 'respiration':
      return RESPIRATION_ROW_H
    case 'pain':
      return LAYOUT.painRowHeight
    default:
      if (node.children?.length) {
        return contentHeight({ ...node, type: 'vstack' }, data)
      }
      return 0
  }
}

/** 含四周外边距的占位高（page 除外） */
function nodeHeight(
  node: LayoutStructureNode,
  data?: ITemperatureChartData | null,
): number {
  const content = contentHeight(node, data)
  if (node.type === 'page' || node.type === 'tableRow') return content
  const m = resolveBlockMargin(node.props)
  return m.top + content + m.bottom
}

/** 预计算结构树绘制高度（含页边距） */
export function measureLayoutStructure(
  root: LayoutStructureNode,
  data?: ITemperatureChartData | null,
): number {
  const insets = resolvePageInsets(root.props)
  return Math.ceil(insets.top + nodeHeight(root, data) + insets.bottom)
}

export function measureLayoutStructureWidth(root?: LayoutStructureNode): number {
  return pageWidthOf(resolvePageInsets(root?.props))
}

/**
 * 纯布局：按树顺序算出各节点包围盒（与 paintTree 游标规则一致，不碰 Konva）。
 */
export function layoutStructureBoxes(
  root: LayoutStructureNode,
  data?: ITemperatureChartData | null,
): Map<string, Box> {
  const insets = resolvePageInsets(root.props)
  const pageW = pageWidthOf(insets)
  const contentX = insets.left
  const contentW = pageW - insets.left - insets.right
  const boxes = new Map<string, Box>()
  let y = insets.top

  function walk(
    node: LayoutStructureNode,
    x: number,
    w: number,
  ): number {
    if (node.type === 'tableRow') return 0

    const applyMargin = node.type !== 'page'
    const m = applyMargin ? resolveBlockMargin(node.props) : { top: 0, right: 0, bottom: 0, left: 0 }
    const outerY = y
    const innerX = x + m.left
    const innerW = Math.max(0, w - m.left - m.right)
    y = outerY + m.top

    let contentH = 0
    switch (node.type) {
      case 'page':
      case 'vstack':
      case 'vitalSection': {
        const startY = y
        const children = node.children ?? []
        const gap = gapOf(node)
        for (let i = 0; i < children.length; i++) {
          walk(children[i]!, innerX, innerW)
          if (i < children.length - 1) y += gap
        }
        contentH = Math.max(0, y - startY)
        break
      }
      case 'table': {
        contentH = tableHeight(node, data)
        let rowY = y
        const visible = data
          ? resolveVisibleTableRows(node, data)
          : (node.children ?? [])
              .filter((c) => c.type === 'tableRow')
              .map((c) => ({
                id: c.id,
                height: tableBaseRowHeight(node.props) * rowHeightMulOf(c.props),
              }))
        for (const row of visible) {
          boxes.set(row.id, new Box(innerX, rowY, innerW, row.height))
          rowY += row.height
        }
        y += contentH
        break
      }
      case 'hstack':
      case 'labelText':
      case 'title':
      case 'timeAxis':
      case 'chart':
      case 'respiration':
      case 'pain': {
        contentH = contentHeight(node, data)
        y += contentH
        break
      }
      default: {
        // 未知类型带 children：按 vstack 展开内容，勿再 walk 同节点（否则外边距会算两次）
        if (node.children?.length) {
          const startY = y
          const children = node.children
          const gap = gapOf(node)
          for (let i = 0; i < children.length; i++) {
            walk(children[i]!, innerX, innerW)
            if (i < children.length - 1) y += gap
          }
          contentH = Math.max(0, y - startY)
        } else {
          contentH = 0
        }
        break
      }
    }

    const totalH = m.top + contentH + m.bottom
    boxes.set(node.id, new Box(x, outerY, w, totalH))
    y = outerY + totalH
    return totalH
  }

  walk(root, contentX, contentW)
  const used = boxes.get(root.id)?.height ?? 0
  boxes.set(root.id, new Box(0, 0, pageW, used + insets.top + insets.bottom))
  return boxes
}
