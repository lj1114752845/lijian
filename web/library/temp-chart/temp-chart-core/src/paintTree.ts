import {
  DAY_COUNT,
  FONT_FAMILY,
  GRID_HEIGHT,
  LAYOUT,
  SLOT_MINOR_COUNT,
  TIME_SLOTS,
} from './constant'
import { Box } from './layout/Box'
import { LayoutConstraints } from './layout/LayoutConstraints'
import { LayoutDirection, MainAlign, CrossAlign } from './layout/LayoutDirection'
import { StackNode } from './layout/StackNode'
import { TitleBlock } from './layout/TitleBlock'
import { LabelTextNode } from './layout/LabelTextNode'
import { createPatientBar } from './components/PatientBar'
import { paintLayoutTree } from './components/paintLayout'
import {
  paintTimeAxis,
  paintChartBand,
  paintRespirationRow,
  paintPainRow,
} from './components/VitalSection'
import { resolveTimeAxisPaintOptions } from './timeSlotStyle'
import { resolveChartPaintColors, type ChartPaintColors } from './chartStyle'
import {
  DEFAULT_CHART_FIELD_BIND,
  resolveChartFieldBind,
  resolvePainBind,
  resolveRespirationBind,
  type BandFieldBind,
  type ChartFieldBind,
} from './dataBind'
import { resolveBreakOnStatus } from './slotStatus'
import { measureSheetTableHeight, paintSheetTable } from './sheetTable'
import {
  RESPIRATION_ROW_H,
  bindBandY,
  createSheetGeometry,
  resolvePageInsets,
  type SheetGeometry,
} from './geometry'
import type { VitalHoverFieldBinds } from './hover'
import {
  resolveBlockMargin,
  textRowContentHeight,
  titleContentHeight,
} from './blockMargin'
import type { KonvaSurface } from './konvaSurface'
import type { ITemperatureChartData, ITemperaturePatient } from './types'
import type { LayoutStructureNode } from './structure'

export interface PaintTreeResult {
  height: number
  nodeBoxes: Map<string, Box>
  /** 供悬浮命中：各 band 最后一次绘制的几何 */
  hoverGeometry: SheetGeometry
  /** 最后一次 chart 积木的配色（供悬浮对齐） */
  chartColors: ChartPaintColors
  /** 最后一次 chart/pain/respiration 字段绑定（供悬浮对齐） */
  fieldBinds: VitalHoverFieldBinds
}

interface WalkCtx {
  surface: KonvaSurface
  data: ITemperatureChartData
  col: SheetGeometry
  y: number
  contentX: number
  contentW: number
  nodeBoxes: Map<string, Box>
  hover: SheetGeometry
  /** 根节点全局字体；单块未设 fontFamily 时继承 */
  fontFamily: string
  chartColors: ChartPaintColors
  chartFieldBind: ChartFieldBind
  painBind: BandFieldBind
  respirationBind: BandFieldBind
}

function record(ctx: WalkCtx, id: string, x: number, y: number, w: number, h: number) {
  ctx.nodeBoxes.set(id, new Box(x, y, w, h))
}

function gapOf(node: LayoutStructureNode): number {
  const g = node.props?.gap
  return typeof g === 'number' && g >= 0 ? g : 0
}

function numProp(
  node: LayoutStructureNode,
  key: string,
  fallback: number,
): number {
  const v = node.props?.[key]
  return typeof v === 'number' && Number.isFinite(v) ? v : fallback
}

function strProp(
  node: LayoutStructureNode,
  key: string,
  fallback = '',
): string {
  const v = node.props?.[key]
  return typeof v === 'string' ? v : fallback
}

function boolProp(
  node: LayoutStructureNode,
  key: string,
  fallback: boolean,
): boolean {
  const v = node.props?.[key]
  return typeof v === 'boolean' ? v : fallback
}

function applyTitleStyle(
  title: TitleBlock,
  node: LayoutStructureNode,
  pageFontFamily: string,
  data: ITemperatureChartData,
): void {
  const field = node.props?.field
  const fieldKey = typeof field === 'string' ? field.trim() : ''
  if (fieldKey && fieldKey in data.patient) {
    title.title = String(
      data.patient[fieldKey as keyof ITemperaturePatient] || '--',
    )
  } else {
    title.title = strProp(node, 'text', '体温单')
  }
  title.fontSize = numProp(node, 'fontSize', 16)
  title.color = strProp(node, 'color') || title.color
  title.bold = boolProp(node, 'bold', true)
  title.fontFamily = strProp(node, 'fontFamily') || pageFontFamily
  title.spaced = boolProp(node, 'spaced', true)
}

function applyLabelStyle(
  label: LabelTextNode,
  node: LayoutStructureNode,
  pageFontFamily: string,
  fallbackSize = 12,
): void {
  label.fontSize = numProp(node, 'fontSize', fallbackSize)
  label.color = strProp(node, 'color') || label.color
  label.labelColor = strProp(node, 'labelColor')
  label.textColor = strProp(node, 'textColor')
  label.fontFamily = strProp(node, 'fontFamily') || pageFontFamily
  label.boldLabel = boolProp(node, 'boldLabel', true)
  label.boldText = boolProp(node, 'boldText', false)
}

function patientFieldsFromHStack(node: LayoutStructureNode, pageFontFamily: string) {
  return (node.children ?? [])
    .filter((c) => c.type === 'labelText')
    .map((c) => ({
      id: c.id,
      label: String(c.props?.label ?? `${c.name}：`),
      field: c.props?.field != null ? String(c.props.field) : undefined,
      text: c.props?.text != null ? String(c.props.text) : undefined,
      fontSize: typeof c.props?.fontSize === 'number' ? c.props.fontSize : 12,
      color: typeof c.props?.color === 'string' ? c.props.color : undefined,
      labelColor:
        typeof c.props?.labelColor === 'string' ? c.props.labelColor : undefined,
      textColor:
        typeof c.props?.textColor === 'string' ? c.props.textColor : undefined,
      fontFamily:
        typeof c.props?.fontFamily === 'string' && c.props.fontFamily
          ? c.props.fontFamily
          : pageFontFamily,
      boldLabel: typeof c.props?.boldLabel === 'boolean' ? c.props.boldLabel : true,
      boldText: typeof c.props?.boldText === 'boolean' ? c.props.boldText : false,
    }))
}

function paintTitleAt(ctx: WalkCtx, node: LayoutStructureNode): number {
  const h = titleContentHeight(node.props)
  const title = new TitleBlock(node.id)
  applyTitleStyle(title, node, ctx.fontFamily, ctx.data)
  title.withSize('100%', h)
  const stack = new StackNode(`wrap_${node.id}`, LayoutDirection.Vertical).addChild(title)
  stack.withSize(ctx.contentW, h)
  stack.measure(new LayoutConstraints(ctx.contentW, h))
  stack.place(new Box(ctx.contentX, ctx.y, ctx.contentW, h))
  paintLayoutTree(ctx.surface, stack)
  record(ctx, node.id, ctx.contentX, ctx.y, ctx.contentW, h)
  return h
}

function paintLabelTextAt(ctx: WalkCtx, node: LayoutStructureNode): number {
  const h = textRowContentHeight(node)
  const label = new LabelTextNode(node.id)
  label.label = strProp(node, 'label', '标签：')
  const field = node.props?.field
  if (typeof field === 'string' && field in ctx.data.patient) {
    label.text = String(
      ctx.data.patient[field as keyof ITemperaturePatient] || '--',
    )
  } else {
    label.text = strProp(node, 'text', '--')
  }
  applyLabelStyle(label, node, ctx.fontFamily, 12)
  const stack = new StackNode(`wrap_${node.id}`, LayoutDirection.Horizontal)
    .withMainAlign(MainAlign.Start)
    .addChild(label)
  stack.withSize(ctx.contentW, h)
  stack.measure(new LayoutConstraints(ctx.contentW, h))
  stack.place(new Box(ctx.contentX, ctx.y, ctx.contentW, h))
  paintLayoutTree(ctx.surface, stack)
  record(ctx, node.id, ctx.contentX, ctx.y, ctx.contentW, h)
  return h
}

function paintHStackAt(ctx: WalkCtx, node: LayoutStructureNode): number {
  const h = textRowContentHeight(node)
  const fields = patientFieldsFromHStack(node, ctx.fontFamily)
  const bar = createPatientBar(ctx.data.patient, {
    id: node.id,
    fields,
    fontFamily: ctx.fontFamily,
  }).withSize(ctx.contentW, h)
  bar.withGap(gapOf(node))
  if (node.props?.mainAlign === 'space-between') {
    bar.withMainAlign(MainAlign.SpaceBetween)
  } else if (node.props?.mainAlign === 'center') {
    bar.withMainAlign(MainAlign.Center)
  } else if (node.props?.mainAlign === 'end') {
    bar.withMainAlign(MainAlign.End)
  } else {
    bar.withMainAlign(MainAlign.Start)
  }
  bar.withCrossAlign(CrossAlign.Center)
  bar.measure(new LayoutConstraints(ctx.contentW, h))
  bar.place(new Box(ctx.contentX, ctx.y, ctx.contentW, h))
  paintLayoutTree(ctx.surface, bar)
  record(ctx, node.id, ctx.contentX, ctx.y, ctx.contentW, h)
  for (const child of bar.children) {
    if (child.layoutBox) ctx.nodeBoxes.set(child.id, child.layoutBox)
  }
  return h
}

function paintVStackAt(ctx: WalkCtx, node: LayoutStructureNode): number {
  const startY = ctx.y
  let cursor = startY
  const children = node.children ?? []
  const gap = gapOf(node)
  for (let i = 0; i < children.length; i++) {
    ctx.y = cursor
    const used = paintNode(ctx, children[i]!)
    cursor += used
    if (i < children.length - 1) cursor += gap
  }
  // 容器内部已推进 cursor；恢复 startY，由父级统一 += used，避免嵌套 vstack 双倍占位
  ctx.y = startY
  const h = Math.max(0, cursor - startY)
  record(ctx, node.id, ctx.contentX, startY, ctx.contentW, h)
  return h
}

function paintBand(
  ctx: WalkCtx,
  node: LayoutStructureNode,
  height: number,
  paint: (g: SheetGeometry) => void,
  anchor: keyof Pick<
    SheetGeometry,
    'dayMetaY' | 'timeAxisY' | 'gridY0' | 'respirationRowY' | 'painRowY' | 'bottomY'
  >,
): number {
  // 积木左右外边距：把页级列几何平移到 contentX，右缘裁到 contentW
  const g = bandGeometryAtContent(ctx, ctx.y)
  paint(g)
  ctx.hover = {
    ...ctx.hover,
    [anchor]: ctx.y,
    gridHeight: GRID_HEIGHT,
  }
  if (anchor === 'gridY0') {
    ctx.hover.gridY0 = ctx.y
    ctx.hover.gridHeight = GRID_HEIGHT
  }
  record(ctx, node.id, ctx.contentX, ctx.y, ctx.contentW, height)
  return height
}

/** 表格/曲线等 band：对齐当前积木 content 盒（含左右外边距），并按可用宽缩放日/档宽 */
function bandGeometryAtContent(ctx: WalkCtx, y: number): SheetGeometry {
  const base = bindBandY(ctx.col, y)
  const left = ctx.contentX
  const right = ctx.contentX + ctx.contentW
  const dx = left - base.padding
  if (dx === 0 && right >= base.gridX1) return base
  const padding = left
  const gridX0 = padding + base.labelColW
  const gridX1 = Math.max(gridX0, Math.min(base.gridX1 + dx, right))
  const gridW = Math.max(0, gridX1 - gridX0)
  const dayW = gridW / DAY_COUNT
  const slotW = dayW / TIME_SLOTS.length
  return {
    ...base,
    padding,
    gridX0,
    gridX1,
    dayW,
    slotW,
    minorW: slotW / SLOT_MINOR_COUNT,
  }
}

function paintNodeContent(ctx: WalkCtx, node: LayoutStructureNode): number {
  switch (node.type) {
    case 'page':
    case 'vstack':
    case 'vitalSection':
      return paintVStackAt(ctx, node)
    case 'hstack':
      return paintHStackAt(ctx, node)
    case 'title':
      return paintTitleAt(ctx, node)
    case 'labelText':
      return paintLabelTextAt(ctx, node)
    case 'table': {
      const h = measureSheetTableHeight(node, ctx.data)
      return paintBand(
        ctx,
        node,
        h,
        (g) => {
          paintSheetTable(ctx.surface, ctx.data, g, node, {
            nodeBoxes: ctx.nodeBoxes,
          })
        },
        node.id === 'bottomTable' ? 'bottomY' : 'dayMetaY',
      )
    }
    case 'tableRow':
      return 0
    case 'timeAxis':
      return paintBand(
        ctx,
        node,
        LAYOUT.headerRowHeight,
        (g) => paintTimeAxis(ctx.surface, g, resolveTimeAxisPaintOptions(node.props)),
        'timeAxisY',
      )
    case 'chart': {
      const chartColors = resolveChartPaintColors(node.props)
      const fieldBind = resolveChartFieldBind(node.props)
      ctx.chartColors = chartColors
      ctx.chartFieldBind = fieldBind
      return paintBand(
        ctx,
        node,
        GRID_HEIGHT,
        (g) =>
          paintChartBand(ctx.surface, ctx.data, g, chartColors, fieldBind, {
            breakOnStatus: resolveBreakOnStatus(node.props),
          }),
        'gridY0',
      )
    }
    case 'respiration': {
      const bandBind = resolveRespirationBind(node.props)
      ctx.respirationBind = bandBind
      return paintBand(
        ctx,
        node,
        RESPIRATION_ROW_H,
        (g) => paintRespirationRow(ctx.surface, ctx.data, g, bandBind),
        'respirationRowY',
      )
    }
    case 'pain': {
      const bandBind = resolvePainBind(node.props)
      ctx.painBind = bandBind
      return paintBand(
        ctx,
        node,
        LAYOUT.painRowHeight,
        (g) => paintPainRow(ctx.surface, ctx.data, g, bandBind),
        'painRowY',
      )
    }
    default:
      if (node.children?.length) return paintVStackAt(ctx, node)
      return 0
  }
}

/** 页根用页边距；其余积木套四周外边距 */
function paintNode(ctx: WalkCtx, node: LayoutStructureNode): number {
  if (node.type === 'page' || node.type === 'tableRow') {
    return paintNodeContent(ctx, node)
  }
  const m = resolveBlockMargin(node.props)
  if (m.top === 0 && m.right === 0 && m.bottom === 0 && m.left === 0) {
    return paintNodeContent(ctx, node)
  }
  const outerX = ctx.contentX
  const outerW = ctx.contentW
  const outerY = ctx.y
  ctx.y = outerY + m.top
  ctx.contentX = outerX + m.left
  ctx.contentW = Math.max(0, outerW - m.left - m.right)
  const contentH = paintNodeContent(ctx, node)
  const totalH = m.top + contentH + m.bottom
  ctx.nodeBoxes.set(node.id, new Box(outerX, outerY, outerW, totalH))
  ctx.y = outerY
  ctx.contentX = outerX
  ctx.contentW = outerW
  return totalH
}

/**
 * 按结构树顺序绘制；树 = 真相。
 */
export function paintLayoutStructure(
  surface: KonvaSurface,
  data: ITemperatureChartData,
  root: LayoutStructureNode,
): PaintTreeResult {
  const insets = resolvePageInsets(root.props)
  const col = createSheetGeometry(insets)
  const pageFont =
    typeof root.props?.fontFamily === 'string' && root.props.fontFamily.trim()
      ? root.props.fontFamily.trim()
      : FONT_FAMILY
  surface.fontFamily = pageFont
  const ctx: WalkCtx = {
    surface,
    data,
    col,
    y: insets.top,
    contentX: insets.left,
    contentW: col.pageWidth - insets.left - insets.right,
    nodeBoxes: new Map(),
    hover: { ...col },
    fontFamily: pageFont,
    chartColors: resolveChartPaintColors(null),
    chartFieldBind: DEFAULT_CHART_FIELD_BIND,
    painBind: resolvePainBind(null),
    respirationBind: resolveRespirationBind(null),
  }

  const used = paintNode(ctx, root)
  ctx.y = insets.top + used
  ctx.nodeBoxes.set(root.id, new Box(0, 0, col.pageWidth, used + insets.top + insets.bottom))
  const height = Math.ceil(ctx.y + insets.bottom)
  ctx.hover.totalHeight = height
  ctx.hover.pageWidth = col.pageWidth
  return {
    height,
    nodeBoxes: ctx.nodeBoxes,
    hoverGeometry: ctx.hover,
    chartColors: ctx.chartColors,
    fieldBinds: {
      chart: ctx.chartFieldBind,
      pain: ctx.painBind,
      respiration: ctx.respirationBind,
    },
  }
}
