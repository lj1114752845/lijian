import Konva from 'konva'

import { COLORS, FONT_FAMILY } from './constant'

export interface ITextOption {
  align?: 'left' | 'center' | 'right'
  baseline?: 'top' | 'middle' | 'bottom' | 'alphabetic'
  color?: string
  size?: number
  bold?: boolean
  fontFamily?: string
}

/** 盒内自动换行（中文按字）；仍装不下时末行省略号 */
export interface ITextBoxOption extends ITextOption {
  /** 行高倍率，默认 1.15 */
  lineHeight?: number
  /** 换行策略，表格中文默认 char */
  wrap?: 'word' | 'char' | 'none'
}

/**
 * 与 CE SvgBuilder 同形 API，落到 Konva.Layer，便于一比一移植 renderer。
 */
export class KonvaSurface {
  readonly layer: Konva.Layer
  private readonly hatchName = 'ce-tc-hatch'
  /** 整页默认字体；根节点 fontFamily 写入，单块可覆盖 */
  fontFamily: string = FONT_FAMILY

  constructor(
    readonly width: number,
    readonly height: number,
  ) {
    this.layer = new Konva.Layer({ listening: false })
    this.layer.add(
      new Konva.Rect({
        x: 0,
        y: 0,
        width,
        height,
        fill: COLORS.background,
        listening: false,
      }),
    )
  }

  /** CE 里 defs 仅注册短绌斜线 pattern；Konva 侧在 polygon 内现场画斜线 */
  defs(_content: string): void {
    /* no-op：hatch 在 polygon(url(#ce-tc-hatch)) 时绘制 */
  }

  polygon(points: Array<[number, number]>, fill: string): void {
    const flat = points.flatMap(([x, y]) => [x, y])
    if (fill.includes(this.hatchName) || fill.includes('hatch')) {
      this.hatchPolygon(points)
      return
    }
    this.layer.add(
      new Konva.Line({
        points: flat,
        closed: true,
        fill,
        strokeEnabled: false,
        listening: false,
      }),
    )
  }

  private hatchPolygon(points: Array<[number, number]>): void {
    if (points.length < 3) return
    let minX = Infinity
    let maxX = -Infinity
    let minY = Infinity
    let maxY = -Infinity
    for (const [x, y] of points) {
      minX = Math.min(minX, x)
      maxX = Math.max(maxX, x)
      minY = Math.min(minY, y)
      maxY = Math.max(maxY, y)
    }
    const group = new Konva.Group({
      listening: false,
      clipFunc: (ctx) => {
        ctx.beginPath()
        ctx.moveTo(points[0]![0], points[0]![1])
        for (let i = 1; i < points.length; i++) {
          ctx.lineTo(points[i]![0], points[i]![1])
        }
        ctx.closePath()
      },
    })
    // CE pattern: 6×6 rotate(45), stroke 0.9 → 斜线间距约 6
    const spacing = 6
    const c0 = minX + minY - (maxY - minY)
    const c1 = maxX + maxY + (maxY - minY)
    for (let c = c0; c <= c1 + 1e-6; c += spacing) {
      group.add(
        new Konva.Line({
          points: [c - maxY, maxY, c - minY, minY],
          stroke: COLORS.red,
          strokeWidth: 0.9,
          listening: false,
        }),
      )
    }
    this.layer.add(group)
  }

  line(
    x1: number,
    y1: number,
    x2: number,
    y2: number,
    stroke: string,
    strokeWidth: number,
    dash: number[] = [],
    cap: 'butt' | 'round' = 'butt',
  ): void {
    this.layer.add(
      new Konva.Line({
        points: [x1, y1, x2, y2],
        stroke,
        strokeWidth,
        dash: dash.length ? dash : undefined,
        lineCap: cap,
        listening: false,
        perfectDrawEnabled: false,
      }),
    )
  }

  fillRect(x: number, y: number, width: number, height: number, fill: string): void {
    this.layer.add(
      new Konva.Rect({
        x,
        y,
        width,
        height,
        fill,
        listening: false,
      }),
    )
  }

  rect(x: number, y: number, width: number, height: number, stroke: string): void {
    this.layer.add(
      new Konva.Rect({
        x,
        y,
        width,
        height,
        stroke,
        strokeWidth: 1,
        fillEnabled: false,
        listening: false,
      }),
    )
  }

  circle(
    cx: number,
    cy: number,
    r: number,
    fill: string,
    stroke: string,
    strokeWidth: number,
  ): void {
    this.layer.add(
      new Konva.Circle({
        x: cx,
        y: cy,
        radius: r,
        fill: fill === 'none' ? undefined : fill,
        stroke: stroke === 'none' ? undefined : stroke,
        strokeWidth,
        listening: false,
      }),
    )
  }

  text(content: string, x: number, y: number, option: ITextOption = {}): void {
    const {
      align = 'left',
      baseline = 'middle',
      color = COLORS.text,
      size = 10,
      bold = false,
      fontFamily = this.fontFamily,
    } = option
    const anchor =
      align === 'center' ? 'middle' : align === 'right' ? 'right' : 'left'
    // CE dominant-baseline=central ≈ Konva middle
    const vert =
      baseline === 'top' ? 'top' : baseline === 'bottom' ? 'bottom' : 'middle'
    this.layer.add(
      new Konva.Text({
        x,
        y,
        text: content,
        fontSize: size,
        fontFamily,
        fontStyle: bold ? 'bold' : 'normal',
        fill: color,
        align: align === 'center' ? 'center' : align === 'right' ? 'right' : 'left',
        verticalAlign: vert === 'middle' ? 'middle' : vert,
        listening: false,
        // 用 offset 模拟 text-anchor：Konva Text 默认左上，需按对齐偏移
        offsetX: 0,
        offsetY: 0,
      }),
    )
    // 校正锚点：测量后设 offset
    const node = this.layer.children[this.layer.children.length - 1] as Konva.Text
    const w = node.width()
    const h = node.height()
    if (anchor === 'middle') node.offsetX(w / 2)
    else if (anchor === 'right') node.offsetX(w)
    if (vert === 'middle') node.offsetY(h / 2)
    else if (vert === 'bottom') node.offsetY(h)
  }

  /**
   * 在矩形盒内绘制文字：按字/词换行，垂直居中；高度仍不够则 ellipsis。
   * x/y 为盒左上角（非锚点）。
   */
  textInBox(
    content: string,
    x: number,
    y: number,
    width: number,
    height: number,
    option: ITextBoxOption = {},
  ): void {
    if (!(width > 0) || !(height > 0) || !content) return
    const {
      align = 'center',
      color = COLORS.text,
      size = 10,
      bold = false,
      fontFamily = this.fontFamily,
      lineHeight = 1.15,
      wrap = 'char',
    } = option
    this.layer.add(
      new Konva.Text({
        x,
        y,
        width,
        height,
        text: content,
        fontSize: size,
        fontFamily,
        fontStyle: bold ? 'bold' : 'normal',
        fill: color,
        align: align === 'center' ? 'center' : align === 'right' ? 'right' : 'left',
        verticalAlign: 'middle',
        wrap,
        ellipsis: true,
        lineHeight,
        listening: false,
        perfectDrawEnabled: false,
      }),
    )
  }

  /** 按当前页字体测宽 */
  measureWidth(text: string, size: number, bold = false, fontFamily?: string): number {
    return measureTextWidth(text, size, bold, fontFamily || this.fontFamily)
  }
}

let measureCtx: CanvasRenderingContext2D | null = null

/** 文本测宽（浏览器 / Node canvas）；失败则按字数估算 */
export function measureTextWidth(
  text: string,
  size: number,
  bold = false,
  fontFamily = FONT_FAMILY,
): number {
  try {
    if (typeof document !== 'undefined') {
      if (!measureCtx) {
        measureCtx = document.createElement('canvas').getContext('2d')
      }
    }
  } catch {
    /* ignore */
  }
  if (!measureCtx) {
    return text.length * size * 0.6
  }
  measureCtx.font = `${bold ? 'bold ' : ''}${size}px ${fontFamily}`
  return measureCtx.measureText(text).width
}
