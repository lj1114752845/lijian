import Konva from 'konva'
import {
  COLORS,
  DAY_COUNT,
  FONT_FAMILY,
  LAYOUT,
  PULSE_MAX,
  PULSE_MIN,
  TEMP_MAX,
  TEMP_MIN,
  TIME_SLOTS,
} from './constant'
import {
  type SheetGeometry,
  painY,
  pulseY,
  recordX,
  temperatureY,
} from './geometry'
import type { ITemperatureChartData, IVitalRecord } from './types'
import {
  DEFAULT_CHART_COLORS,
  type ChartPaintColors,
} from './chartStyle'
import {
  DEFAULT_CHART_FIELD_BIND,
  readVitalSlotNumber,
  resolvePainBind,
  resolveRespirationBind,
  type BandFieldBind,
  type ChartFieldBind,
} from './dataBind'
import { temperatureSiteLabel } from './temperatureSite'
import { dedupeVitalRecords } from './vitalRecords'

/** 0–24 小时（含分钟小数）→ HH:mm */
function formatTimeOfDay(t: number): string {
  const total = Math.round(t * 60)
  const h = Math.floor(total / 60) % 24
  const m = total % 60
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`
}

/** 悬浮一行：文案 + 与曲线一致的颜色 */
export interface HoverTextLine {
  text: string
  color: string
}

const TIP_MUTED = '#4b5563'
const TIP_PAD_X = 8
const TIP_PAD_Y = 6
const TIP_FONT = 11
const TIP_LINE = 1.35
const TIP_BG = '#ffffff'
const TIP_BORDER = '#d1d5db'

export interface VitalHoverFieldBinds {
  chart?: ChartFieldBind
  pain?: BandFieldBind
  respiration?: BandFieldBind
}

/** 与绘制配色对齐的生命体征悬浮行（尊重 tempField/pulseField 等绑定） */
export function buildVitalHoverLines(
  record: IVitalRecord,
  colors: ChartPaintColors = DEFAULT_CHART_COLORS,
  binds: VitalHoverFieldBinds = {},
): HoverTextLine[] {
  const chart = binds.chart ?? DEFAULT_CHART_FIELD_BIND
  const painBind = binds.pain ?? resolvePainBind(null)
  const respBind = binds.respiration ?? resolveRespirationBind(null)
  const timeText =
    record.timeOfDay != null && Number.isFinite(record.timeOfDay)
      ? formatTimeOfDay(record.timeOfDay)
      : `${TIME_SLOTS[record.slot]}:00`
  const lines: HoverTextLine[] = [
    { text: `第${record.dayIndex + 1}天  ${timeText}`, color: TIP_MUTED },
  ]
  const temperature = readVitalSlotNumber(record, chart.tempField)
  if (temperature != null) {
    const site =
      chart.tempField === 'temperature'
        ? temperatureSiteLabel(record.temperatureSite)
        : temperatureSiteLabel('oral')
    lines.push({
      text: `体温  ${temperature}℃（${site}）`,
      color: colors.tempColor,
    })
    if (record.temperature2 != null) {
      lines.push({
        text: `复测  ${record.temperature2}℃`,
        color: colors.coolingColor,
      })
    }
  }
  const pulse = readVitalSlotNumber(record, chart.pulseField)
  if (pulse != null) {
    lines.push({
      text: `脉搏  ${pulse}次/分`,
      color: colors.pulseColor,
    })
  }
  const heartRate = readVitalSlotNumber(record, chart.heartRateField)
  if (heartRate != null) {
    lines.push({
      text: `心率  ${heartRate}次/分`,
      color: colors.heartRateColor,
    })
  }
  const respiration = readVitalSlotNumber(record, respBind.slotField)
  if (respiration != null) {
    lines.push({
      text: `呼吸  ${respiration}次/分`,
      color: COLORS.text,
    })
  }
  const pain = readVitalSlotNumber(record, painBind.slotField)
  if (pain != null) {
    lines.push({
      text: `疼痛  ${pain}分`,
      color: COLORS.red,
    })
  }
  return lines
}

/** 悬浮文案（纯文本，便于单测） */
export function formatVitalHoverText(record: IVitalRecord): string {
  return buildVitalHoverLines(record)
    .map((l) => l.text)
    .join('\n')
}

function makeHit(
  x: number,
  y: number,
  r: number,
  lines: HoverTextLine[],
  onShow: (lines: HoverTextLine[], hx: number, hy: number) => void,
  onHide: () => void,
): Konva.Circle {
  const hit = new Konva.Circle({
    x,
    y,
    radius: r,
    fill: 'rgba(0,0,0,0.001)',
    listening: true,
  })
  hit.on('mouseenter', () => {
    const stage = hit.getStage()
    if (stage) stage.container().style.cursor = 'pointer'
    onShow(lines, x, y)
  })
  hit.on('mouseleave', () => {
    const stage = hit.getStage()
    if (stage) stage.container().style.cursor = 'default'
    onHide()
  })
  return hit
}

/**
 * 构建悬浮命中组（可挂到 Stage 的 Layer，或竖版旋转 Group）。
 * 提示行颜色与体温(蓝)/脉搏(红)/心率(红)/疼痛(红) 等绘制色一致。
 */
export function buildHoverGroup(
  data: ITemperatureChartData,
  g: SheetGeometry,
  options?: {
    fontFamily?: string
    chartColors?: ChartPaintColors
    fieldBinds?: VitalHoverFieldBinds
  },
): Konva.Group {
  const fontFamily = options?.fontFamily || FONT_FAMILY
  const chartColors = options?.chartColors ?? DEFAULT_CHART_COLORS
  const binds = options?.fieldBinds ?? {}
  const chart = binds.chart ?? DEFAULT_CHART_FIELD_BIND
  const painBind = binds.pain ?? resolvePainBind(null)
  const respBind = binds.respiration ?? resolveRespirationBind(null)
  const root = new Konva.Group({ name: 'tc-hover', listening: true })
  const hits = new Konva.Group({ listening: true })

  const tip = new Konva.Group({
    visible: false,
    listening: false,
    opacity: 0.96,
  })
  const tipBg = new Konva.Rect({
    fill: TIP_BG,
    stroke: TIP_BORDER,
    strokeWidth: 1,
    cornerRadius: 4,
    shadowColor: 'rgba(0,0,0,0.18)',
    shadowBlur: 8,
    shadowOffsetY: 2,
    shadowOpacity: 1,
    listening: false,
  })
  const tipLines = new Konva.Group({ listening: false })
  tip.add(tipBg)
  tip.add(tipLines)

  const redraw = () => {
    root.getLayer()?.batchDraw()
  }

  const show = (lines: HoverTextLine[], hx: number, hy: number) => {
    tipLines.destroyChildren()
    let maxW = 0
    const lineH = TIP_FONT * TIP_LINE
    lines.forEach((line, i) => {
      const t = new Konva.Text({
        x: TIP_PAD_X,
        y: TIP_PAD_Y + i * lineH,
        text: line.text,
        fontFamily,
        fontSize: TIP_FONT,
        fill: line.color,
        listening: false,
      })
      tipLines.add(t)
      maxW = Math.max(maxW, t.width())
    })
    const boxW = maxW + TIP_PAD_X * 2
    const boxH = TIP_PAD_Y * 2 + lines.length * lineH
    tipBg.width(boxW)
    tipBg.height(boxH)

    const nearTop = hy < g.gridY0 + 40
    const tipX = hx - boxW / 2
    const tipY = nearTop ? hy + 14 : hy - 12 - boxH
    tip.position({ x: tipX, y: tipY })

    const pad = 4
    let nx = tip.x()
    if (nx < pad) nx = pad
    if (nx + boxW > g.pageWidth - pad) nx = g.pageWidth - pad - boxW
    tip.x(nx)
    tip.visible(true)
    redraw()
  }
  const hide = () => {
    tip.visible(false)
    redraw()
  }

  const records = dedupeVitalRecords(
    data.vitals.filter(
      (r) =>
        r.dayIndex >= 0 &&
        r.dayIndex < DAY_COUNT &&
        r.slot >= 0 &&
        r.slot < TIME_SLOTS.length,
    ),
  )

  for (const record of records) {
    const lines = buildVitalHoverLines(record, chartColors, binds)
    const cx = recordX(g, record)

    const temperature = readVitalSlotNumber(record, chart.tempField)
    if (temperature != null) {
      const x = cx
      const clamped = Math.min(Math.max(temperature, TEMP_MIN), TEMP_MAX)
      const y = temperatureY(g, clamped)
      hits.add(makeHit(x, y, 10, lines, show, hide))
      if (record.temperature2 != null) {
        const t2 = Math.min(Math.max(record.temperature2, TEMP_MIN), TEMP_MAX)
        hits.add(makeHit(x, temperatureY(g, t2), 10, lines, show, hide))
      }
    }
    const pulse = readVitalSlotNumber(record, chart.pulseField)
    if (pulse != null) {
      const y = pulseY(g, Math.min(Math.max(pulse, PULSE_MIN), PULSE_MAX))
      hits.add(makeHit(cx, y, 10, lines, show, hide))
    }
    const heartRate = readVitalSlotNumber(record, chart.heartRateField)
    if (heartRate != null) {
      const y = pulseY(
        g,
        Math.min(Math.max(heartRate, PULSE_MIN), PULSE_MAX),
      )
      hits.add(makeHit(cx, y, 10, lines, show, hide))
    }
    if (readVitalSlotNumber(record, respBind.slotField) != null) {
      const y = g.respirationRowY + 9
      hits.add(makeHit(cx, y, 9, lines, show, hide))
    }
    const pain = readVitalSlotNumber(record, painBind.slotField)
    if (pain != null) {
      const y = painY(g.painRowY, LAYOUT.painRowHeight, pain)
      hits.add(makeHit(cx, y, 10, lines, show, hide))
    }
  }

  root.add(hits)
  root.add(tip)
  return root
}
