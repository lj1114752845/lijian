import {
  COLORS,
  DAY_COUNT,
  GRID_HEIGHT,
  LAYOUT,
  PULSE_MAX,
  PULSE_MIN,
  SHEET_LABELS,
  SLOT_MINOR_COUNT,
  TEMP_MAX,
  TEMP_MIN,
  TEMP_MINOR_PER_MAJOR,
  TIME_SLOTS,
} from '../constant'
import {
  MINOR_H,
  RESPIRATION_ROW_H,
  type SheetGeometry,
  painY,
  pulseY,
  recordX,
  timeOfDayX,
  temperatureY,
} from '../geometry'
import { type KonvaSurface } from '../konvaSurface'
import type { ITemperatureChartData, IVitalRecord } from '../types'
import {
  drawArrow,
  drawCircleSymbol,
  drawCrossSymbol,
  drawDotSymbol,
  drawVerticalLabel,
} from './drawSymbols'
import {
  parseRedHours,
  parseSlotColorMode,
  resolveTimeSlotColor,
  type TimeAxisPaintOptions,
} from '../timeSlotStyle'
import {
  DEFAULT_CHART_COLORS,
  type ChartPaintColors,
} from '../chartStyle'
import {
  DEFAULT_CHART_FIELD_BIND,
  readVitalSlotNumber,
  resolvePainBind,
  resolveRespirationBind,
  type BandFieldBind,
  type ChartFieldBind,
} from '../dataBind'
import {
  STATUS_MARK_COLOR,
  hasVitalSlotStatus,
  isStatusBelow35,
  parseVitalSlotStatus,
  resolveBreakOnStatus,
  vitalSlotStatusLabel,
} from '../slotStatus'
import { normalizeTemperatureSite } from '../temperatureSite'
import { chronologicalKey, dedupeVitalRecords } from '../vitalRecords'

/**
 * 生命体征主区绘制入口（结构树子节点分别调用下列函数）。
 */

export function paintTimeAxis(
  svg: KonvaSurface,
  g: SheetGeometry,
  options?: TimeAxisPaintOptions,
): void {
  drawTimeAxis(svg, g, options)
}

export function paintChartBand(
  svg: KonvaSurface,
  data: ITemperatureChartData,
  g: SheetGeometry,
  colors: ChartPaintColors = DEFAULT_CHART_COLORS,
  fields: ChartFieldBind = DEFAULT_CHART_FIELD_BIND,
  options?: { breakOnStatus?: boolean },
): void {
  drawGrid(svg, g, colors)
  drawEvents(svg, data, g)
  drawVitals(svg, data, g, colors, fields, {
    breakOnStatus: options?.breakOnStatus ?? true,
  })
}

export function paintRespirationRow(
  svg: KonvaSurface,
  data: ITemperatureChartData,
  g: SheetGeometry,
  bind: BandFieldBind = resolveRespirationBind(null),
): void {
  drawRespirationRow(svg, data, g, bind)
}

export function paintPainRow(
  svg: KonvaSurface,
  data: ITemperatureChartData,
  g: SheetGeometry,
  bind: BandFieldBind = resolvePainBind(null),
): void {
  drawPainRow(svg, data, g, bind)
}

/** 时间行 */
function drawTimeAxis(
  svg: KonvaSurface,
  g: SheetGeometry,
  options?: TimeAxisPaintOptions,
): void {
  const tableX = g.padding
  const tableW = g.gridX1 - tableX
  const rowH = LAYOUT.headerRowHeight
  const tableY = g.timeAxisY
  const tableBottom = tableY + rowH
  const mode = parseSlotColorMode(options?.slotColorMode)
  const redHours = parseRedHours(options?.redHours)

  svg.rect(tableX, tableY, tableW, rowH, COLORS.gridBoundary)
  svg.line(
    tableX + g.labelColW,
    tableY,
    tableX + g.labelColW,
    tableBottom,
    COLORS.gridBoundary,
    0.9,
  )
  for (let day = 1; day < DAY_COUNT; day++) {
    const x = g.gridX0 + day * g.dayW
    svg.line(x, tableY, x, tableBottom, COLORS.red, 1.1)
  }
  const totalSlots = DAY_COUNT * TIME_SLOTS.length
  for (let s = 1; s < totalSlots; s++) {
    const x = g.gridX0 + s * g.slotW
    svg.line(x, tableY, x, tableBottom, COLORS.gridBoundary, 0.8)
  }
  svg.text(SHEET_LABELS.time, tableX + g.labelColW / 2, tableY + rowH / 2, {
    align: 'center',
  })
  TIME_SLOTS.forEach((slot, slotIndex) => {
    const color = resolveTimeSlotColor(slot, mode, redHours)
    for (let day = 0; day < DAY_COUNT; day++) {
      const left = g.gridX0 + (day * TIME_SLOTS.length + slotIndex) * g.slotW
      svg.text(`${slot}`, left + g.slotW / 2, tableY + rowH / 2, {
        align: 'center',
        color,
      })
    }
  })
}

function drawGrid(
  svg: KonvaSurface,
  g: SheetGeometry,
  colors: ChartPaintColors = DEFAULT_CHART_COLORS,
): void {
  // 夜间时段（18:00-06:00，即 18/22/2/6 时档）浅色背景，便于快速区分日夜
  const nightSlots = [0, 1, 4, 5]
  for (let day = 0; day < DAY_COUNT; day++) {
    nightSlots.forEach((slot) => {
      const x0 = g.gridX0 + (day * TIME_SLOTS.length + slot) * g.slotW
      svg.fillRect(x0, g.gridY0, g.slotW, GRID_HEIGHT, COLORS.night)
    })
  }
  const totalCols = DAY_COUNT * TIME_SLOTS.length * SLOT_MINOR_COUNT
  const totalRows = (TEMP_MAX - TEMP_MIN) * TEMP_MINOR_PER_MAJOR
  // 竖线：小格 / 时间档 / 天边界三档，跨天界线用红色（经典三测单样式）
  for (let col = 0; col <= totalCols; col++) {
    const x = g.gridX0 + col * g.minorW
    const isDayBoundary = col % (TIME_SLOTS.length * SLOT_MINOR_COUNT) === 0
    const isEdge = col === 0 || col === totalCols
    if (isDayBoundary) {
      svg.line(
        x,
        g.gridY0,
        x,
        g.gridY0 + GRID_HEIGHT,
        isEdge ? COLORS.gridBoundary : COLORS.red,
        1.2,
      )
    } else if (col % SLOT_MINOR_COUNT === 0) {
      svg.line(x, g.gridY0, x, g.gridY0 + GRID_HEIGHT, COLORS.gridMajor, 0.9)
    } else {
      svg.line(x, g.gridY0, x, g.gridY0 + GRID_HEIGHT, COLORS.gridMinor, 0.5)
    }
  }
  // 横线：整度刻度线（1℃ / 20次/分）为中灰骨架线，
  // 37℃ 正常体温参考线用红色（经典三测单样式），0.2℃ 小格线淡而贯通
  for (let row = 0; row <= totalRows; row++) {
    const y = g.gridY0 + row * g.minorH
    if (row % TEMP_MINOR_PER_MAJOR === 0) {
      const temperature = TEMP_MAX - row / TEMP_MINOR_PER_MAJOR
      svg.line(
        g.gridX0,
        y,
        g.gridX1,
        y,
        temperature === 37 ? COLORS.red : COLORS.gridMajor,
        0.9,
      )
    } else {
      svg.line(g.gridX0, y, g.gridX1, y, COLORS.gridMinor, 0.5)
    }
  }
  // 左侧刻度栏：脉搏列（红 180~40）与体温列（蓝 42~35）两条窄列，
  // 栏内不画横线（标准三测单做法）；竖排栏目标签写在列内左缘。
  // 数字整串绘制，故先用白底清掉穿过该列的网格线，保留顶/底外框，
  // 否则边框会被擦断、上下两个刻度数字骑在线上分不清归属
  const gridBottom = g.gridY0 + GRID_HEIGHT
  const axisLeft = g.padding
  const pulseColRight = axisLeft + LAYOUT.axisPulseWidth
  const axisRight = g.gridX0 - 1
  svg.fillRect(
    axisLeft,
    g.gridY0 + 0.6,
    axisRight - axisLeft,
    GRID_HEIGHT - 1.2,
    COLORS.background,
  )
  svg.line(axisLeft, g.gridY0, axisLeft, gridBottom, COLORS.gridBoundary, 1)
  // 脉搏列与体温列分界竖线
  svg.line(
    pulseColRight,
    g.gridY0,
    pulseColRight,
    gridBottom,
    COLORS.gridBoundary,
    0.9,
  )
  // 体温刻度：蓝色（与体温曲线一致）
  for (let t = TEMP_MAX; t >= TEMP_MIN; t--) {
    let y = temperatureY(g, t)
    if (t === TEMP_MAX) y += 6
    else if (t === TEMP_MIN) y -= 6
    svg.text(`${t}`, g.gridX0 - 4, y, {
      align: 'right',
      color: colors.tempColor,
      size: 10,
    })
  }
  // 脉搏刻度：与脉搏/心率曲线一致
  const pulsePerMajor = (PULSE_MAX - PULSE_MIN) / 7
  for (let v = PULSE_MAX; v >= PULSE_MIN; v -= pulsePerMajor) {
    let y = pulseY(g, v)
    if (v === PULSE_MAX) y += 6
    else if (v === PULSE_MIN) y -= 6
    svg.text(`${v}`, pulseColRight - 3, y, {
      align: 'right',
      color: colors.pulseColor,
      size: 10,
    })
  }
  // 竖排栏目标签：随 chart 配色
  const pulseLabelX = axisLeft + 8
  const heartLabelX = axisLeft + 20
  const labelTop = g.gridY0 + 16
  const labelSize = 9
  const labelStep = labelSize + 2
  drawVerticalLabel(
    svg,
    '脉搏',
    pulseLabelX,
    labelTop,
    colors.pulseColor,
    labelSize,
  )
  drawVerticalLabel(
    svg,
    '心率',
    heartLabelX,
    labelTop,
    colors.heartRateColor,
    labelSize,
  )
  drawVerticalLabel(
    svg,
    '次/分',
    (pulseLabelX + heartLabelX) / 2,
    labelTop + 2 * labelStep,
    colors.pulseColor,
    labelSize,
  )
  drawVerticalLabel(
    svg,
    '体温℃',
    pulseColRight + 9,
    labelTop,
    colors.tempColor,
  )
}

function drawEvents(
  svg: KonvaSurface,
  data: ITemperatureChartData,
  g: SheetGeometry,
): void {
  // 事件标注（经典三测单样式）：在对应时间档格内自上而下竖排书写，
  // 时间用小字紧随其后（入院日期 -> 十时 -> 三十分），
  // 该时间档左缘画红色虚线贯穿主图，与 40℃ 线以上区域共同形成标注带。
  const events = data.events || []
  // 竖排文字的横向占位即文字实际宽度，依次排列以避免相邻事件叠压
  let occupiedRight = 0
  events.forEach((event) => {
    if (event.dayIndex < 0 || event.dayIndex >= DAY_COUNT) return
    if (event.slot < 0 || event.slot >= TIME_SLOTS.length) return
    // 有真实时刻按时间轴定位；否则回落到时间档左缘
    const slotLeft =
      event.timeOfDay != null
        ? timeOfDayX(g, event.dayIndex, event.timeOfDay)
        : g.gridX0 + (event.dayIndex * TIME_SLOTS.length + event.slot) * g.slotW
    // 竖排文字横向只占一个字的宽度，用单字宽度估算占位，避免过度右移
    const textWidth = svg.measureWidth('入', 8)
    // 与前一个事件文字太近时右移让位（同一时间档内并列书写）
    const left = Math.max(slotLeft, occupiedRight)
    // 文字写在虚线右侧，避免与虚线重叠导致难以辨认
    const x = left + textWidth / 2 + 2
    occupiedRight = x + textWidth / 2 + 3
    // 竖虚线对齐该时间档起始刻度，且自 42℃ 线起贯穿到网格底部
    const gridTop = temperatureY(g, TEMP_MAX)
    svg.line(
      left,
      gridTop,
      left,
      g.gridY0 + GRID_HEIGHT,
      COLORS.red,
      0.8,
      [4, 3],
    )
    // 竖排：事件名逐字下排，时间（09:30 -> 九时三十分）用小字紧随其后，
    // 整段落在 40-42℃ 标注带内（下限为 40℃ 线），避免压到体温曲线
    const labelSize = 8
    const timeSize = 7
    const labelChars = Array.from(event.label)
    const timeChars = Array.from(formatEventTime(event.time))
    // 标注带净高 = 40℃ 线到 42℃ 线
    const bandHeight = 2 * TEMP_MINOR_PER_MAJOR * g.minorH
    const totalChars = labelChars.length + timeChars.length
    const step = Math.min(
      labelSize + 1,
      (bandHeight - 2) / Math.max(totalChars, 1),
    )
    let cursor = gridTop + step / 2
    const pushChars = (chars: string[], size: number) => {
      chars.forEach((char) => {
        svg.text(char, x, cursor, {
          align: 'center',
          color: COLORS.red,
          size,
        })
        cursor += step
      })
    }
    pushChars(labelChars, labelSize)
    pushChars(timeChars, timeSize)
  })
}

/** 事件时间转中文时刻（09:30 -> 九时三十分），竖排时更易读 */
function formatEventTime(time?: string): string {
  if (!time) return ''
  const match = time.match(/^(\d{1,2}):(\d{1,2})$/)
  if (!match) return time
  const hour = Number(match[1])
  const minute = Number(match[2])
  if (hour < 0 || hour > 23 || minute < 0 || minute > 59) return time
  const digits = ['零', '一', '二', '三', '四', '五', '六', '七', '八', '九']
  const toChinese = (value: number): string => {
    if (value < 10) return digits[value]
    if (value === 10) return '十'
    if (value < 20) return `十${digits[value - 10]}`
    const tens = Math.floor(value / 10)
    const ones = value % 10
    return `${digits[tens]}十${ones ? digits[ones] : ''}`
  }
  return `${toChinese(hour)}时${minute === 0 ? '' : `${toChinese(minute)}分`}`
}

interface IPlotPoint {
  x: number
  y: number
  record: IVitalRecord
}

/** 两点之间（不含端点）是否夹有状态档 */
function hasStatusBetween(
  records: IVitalRecord[],
  a: IVitalRecord,
  b: IVitalRecord,
): boolean {
  const lo = Math.min(chronologicalKey(a), chronologicalKey(b))
  const hi = Math.max(chronologicalKey(a), chronologicalKey(b))
  return records.some((r) => {
    const k = chronologicalKey(r)
    return (
      k > lo &&
      k < hi &&
      hasVitalSlotStatus(parseVitalSlotStatus(r.status))
    )
  })
}

function connectPlotPoints(
  points: IPlotPoint[],
  allRecords: IVitalRecord[],
  breakOnStatus: boolean,
  stroke: (prev: IPlotPoint, cur: IPlotPoint) => void,
): void {
  for (let i = 1; i < points.length; i++) {
    const prev = points[i - 1]!
    const cur = points[i]!
    if (breakOnStatus && hasStatusBetween(allRecords, prev.record, cur.record)) {
      continue
    }
    stroke(prev, cur)
  }
}

function drawSlotStatusMarks(
  svg: KonvaSurface,
  records: IVitalRecord[],
  g: SheetGeometry,
): void {
  for (const record of records) {
    const status = parseVitalSlotStatus(record.status)
    const label = vitalSlotStatusLabel(status)
    if (!label) continue
    const x = recordX(g, record)
    if (isStatusBelow35(status)) {
      const y35 = temperatureY(g, TEMP_MIN)
      const maxH = MINOR_H * 2
      drawVerticalLabel(svg, label, x, y35 - maxH - 2, STATUS_MARK_COLOR, 9)
    } else {
      const yTop = temperatureY(g, TEMP_MAX)
      drawVerticalLabel(svg, label, x, yTop + 2, STATUS_MARK_COLOR, 9)
    }
  }
}

function drawVitals(
  svg: KonvaSurface,
  data: ITemperatureChartData,
  g: SheetGeometry,
  colors: ChartPaintColors = DEFAULT_CHART_COLORS,
  fields: ChartFieldBind = DEFAULT_CHART_FIELD_BIND,
  options?: { breakOnStatus?: boolean },
): void {
  const breakOnStatus = options?.breakOnStatus ?? true
  const records = dedupeVitalRecords(
    [...data.vitals].filter(
      (record) =>
        record.dayIndex >= 0 &&
        record.dayIndex < DAY_COUNT &&
        record.slot >= 0 &&
        record.slot < TIME_SLOTS.length,
    ),
  ).sort((a, b) => chronologicalKey(a) - chronologicalKey(b))

  drawSlotStatusMarks(svg, records, g)

  // 有状态的时点不参与温/脉/心数值点
  const numericRecords = records.filter(
    (r) => !hasVitalSlotStatus(parseVitalSlotStatus(r.status)),
  )

  // ---- 体温：默认蓝；同档 temperature2 复测（红圈 + 升降连线）----
  const regularTemps: IPlotPoint[] = []
  numericRecords.forEach((record) => {
    const temperature = readVitalSlotNumber(record, fields.tempField)
    if (temperature == null) return
    const x = recordX(g, record)
    const clamped = Math.min(Math.max(temperature, TEMP_MIN), TEMP_MAX)
    regularTemps.push({
      x,
      y: temperatureY(g, clamped),
      record,
    })
  })
  connectPlotPoints(
    regularTemps,
    records,
    breakOnStatus,
    (prev, cur) => {
      svg.line(prev.x, prev.y, cur.x, cur.y, colors.tempColor, 1.4, [], 'round')
    },
  )
  const drawTempSymbol = (point: IPlotPoint) => {
    const { x, y, record } = point
    const temperature = readVitalSlotNumber(record, fields.tempField)
    if (temperature == null) return
    const site =
      fields.tempField === 'temperature'
        ? normalizeTemperatureSite(record.temperatureSite)
        : 'oral'
    if (site === 'oral') {
      drawDotSymbol(svg, x, y, 6, colors.tempColor)
    } else if (site === 'rectum') {
      drawCircleSymbol(svg, x, y, 6, colors.tempColor)
    } else {
      drawCrossSymbol(svg, x, y, 6, colors.tempColor)
    }
    if (temperature < TEMP_MIN) {
      drawArrow(svg, x, y, MINOR_H * 2, true, colors.tempColor)
    } else if (temperature > TEMP_MAX) {
      drawArrow(svg, x, y, MINOR_H, false, colors.tempColor)
    }
    if (
      fields.tempField === 'temperature' &&
      typeof record.temperature2 === 'number' &&
      Number.isFinite(record.temperature2)
    ) {
      const t2 = Math.min(Math.max(record.temperature2, TEMP_MIN), TEMP_MAX)
      const y2 = temperatureY(g, t2)
      const dash =
        record.temperature2 < temperature
          ? ([3, 2] as number[])
          : record.temperature2 > temperature
            ? []
            : ([3, 2] as number[])
      svg.line(x, y, x, y2, colors.coolingColor, 1, dash)
      drawCircleSymbol(svg, x, y2, 6, colors.coolingColor)
    }
  }
  regularTemps.forEach((point) => drawTempSymbol(point))

  // ---- 脉搏● + 心率○ ----
  const pulsePoints: IPlotPoint[] = numericRecords
    .map((record) => {
      const pulse = readVitalSlotNumber(record, fields.pulseField)
      if (pulse == null) return null
      return {
        x: recordX(g, record),
        y: pulseY(g, Math.min(Math.max(pulse, PULSE_MIN), PULSE_MAX)),
        record,
      }
    })
    .filter((p): p is IPlotPoint => p != null)
  const heartPoints: IPlotPoint[] = numericRecords
    .map((record) => {
      const heartRate = readVitalSlotNumber(record, fields.heartRateField)
      if (heartRate == null) return null
      return {
        x: recordX(g, record),
        y: pulseY(g, Math.min(Math.max(heartRate, PULSE_MIN), PULSE_MAX)),
        record,
      }
    })
    .filter((p): p is IPlotPoint => p != null)
  // 脉搏短绌斜线阴影
  const overlapSlots = heartPoints
    .map((heart) => ({
      index: pulsePoints.findIndex(
        (point) =>
          point.record.dayIndex === heart.record.dayIndex &&
          chronologicalKey(point.record) === chronologicalKey(heart.record),
      ),
      heart,
    }))
    .filter((item) => item.index >= 0)
  if (overlapSlots.length >= 2) {
    let segment: { index: number; heart: IPlotPoint }[] = []
    const flushSegment = () => {
      if (segment.length >= 2) {
        const points: Array<[number, number]> = segment.map((item) => [
          pulsePoints[item.index].x,
          pulsePoints[item.index].y,
        ])
        for (let i = segment.length - 1; i >= 0; i--) {
          points.push([segment[i].heart.x, segment[i].heart.y])
        }
        svg.polygon(points, 'url(#ce-tc-hatch)')
      }
      segment = []
    }
    segment.push(overlapSlots[0])
    for (let i = 1; i < overlapSlots.length; i++) {
      const prev = overlapSlots[i - 1]
      const cur = overlapSlots[i]
      const curDay = cur.heart.record.dayIndex
      const prevDay = prev.heart.record.dayIndex
      const adjacent =
        cur.index === prev.index + 1 &&
        (curDay === prevDay || curDay === prevDay + 1)
      if (adjacent) {
        segment.push(cur)
      } else {
        flushSegment()
        segment.push(cur)
      }
    }
    flushSegment()
  }
  connectPlotPoints(pulsePoints, records, breakOnStatus, (prev, cur) => {
    svg.line(prev.x, prev.y, cur.x, cur.y, colors.pulseColor, 1.4, [], 'round')
  })
  connectPlotPoints(heartPoints, records, breakOnStatus, (prev, cur) => {
    svg.line(
      prev.x,
      prev.y,
      cur.x,
      cur.y,
      colors.heartRateColor,
      1.4,
      [],
      'round',
    )
  })
  heartPoints.forEach((heart) => {
    const pulse = pulsePoints.find(
      (point) =>
        point.record.dayIndex === heart.record.dayIndex &&
        chronologicalKey(point.record) === chronologicalKey(heart.record),
    )
    if (pulse && Math.abs(pulse.y - heart.y) > 4) {
      svg.line(pulse.x, pulse.y, heart.x, heart.y, colors.pulseColor, 1)
    }
  })
  pulsePoints.forEach((point) => {
    const tempPoint = regularTemps.find(
      (candidate) =>
        candidate.record.dayIndex === point.record.dayIndex &&
        chronologicalKey(candidate.record) === chronologicalKey(point.record) &&
        Math.abs(candidate.y - point.y) < 5,
    )
    if (tempPoint) {
      drawCircleSymbol(svg, tempPoint.x, tempPoint.y, 8.5, colors.pulseColor, 1.3)
      return
    }
    drawDotSymbol(svg, point.x, point.y, 6, colors.pulseColor)
    const pulseVal = readVitalSlotNumber(point.record, fields.pulseField)
    if (pulseVal != null && pulseVal > PULSE_MAX) {
      drawArrow(svg, point.x, point.y, MINOR_H, false, colors.pulseColor)
    } else if (pulseVal != null && pulseVal < PULSE_MIN) {
      drawArrow(svg, point.x, point.y, MINOR_H, true, colors.pulseColor)
    }
  })
  heartPoints.forEach((point) => {
    drawCircleSymbol(svg, point.x, point.y, 6, colors.heartRateColor)
  })
}

function drawRespirationRow(
  svg: KonvaSurface,
  data: ITemperatureChartData,
  g: SheetGeometry,
  bind: BandFieldBind = resolveRespirationBind(null),
): void {
  const rowY = g.respirationRowY
  const rowH = RESPIRATION_ROW_H
  // 呼吸以黑色数字记录，相邻数字上下错开（规范数字记录法）
  svg.rect(g.padding, rowY, g.gridX1 - g.padding, rowH, COLORS.gridBoundary)
  svg.line(
    g.padding + g.labelColW,
    rowY,
    g.padding + g.labelColW,
    rowY + rowH,
    COLORS.gridBoundary,
    0.9,
  )
  // 按时间档细分竖线（末档格延伸至表格右缘；跨天界线红色与主图贯通）
  const respTotalSlots = DAY_COUNT * TIME_SLOTS.length
  for (let s = 1; s < respTotalSlots; s++) {
    const x = g.gridX0 + s * g.slotW
    const isDayBoundary = s % TIME_SLOTS.length === 0
    svg.line(
      x,
      rowY,
      x,
      rowY + rowH,
      isDayBoundary ? COLORS.red : COLORS.gridBoundary,
      isDayBoundary ? 1.1 : 0.8,
    )
  }
  // 标签横向单行，与底部表格行名左缘对齐（标准三测单样式）
  svg.text('呼吸(次/分)', g.padding + 6, rowY + rowH / 2, { size: 10 })
  const markKey = (bind.markField ?? 'respirationMark').trim()
  let sequence = 0
  data.vitals
    .filter((record) => {
      if (
        record.dayIndex < 0 ||
        record.dayIndex >= DAY_COUNT ||
        record.slot < 0 ||
        record.slot >= TIME_SLOTS.length
      ) {
        return false
      }
      if (markKey) {
        const mark = String(
          (record as unknown as Record<string, unknown>)[markKey] ?? '',
        ).trim()
        if (mark) return true
      }
      return readVitalSlotNumber(record, bind.slotField) != null
    })
    .sort((a, b) => chronologicalKey(a) - chronologicalKey(b))
    .forEach((record) => {
      const cx = recordX(g, record)
      const y = rowY + (sequence % 2 === 0 ? rowH * 0.32 : rowH * 0.72)
      const mark = markKey
        ? String(
            (record as unknown as Record<string, unknown>)[markKey] ?? '',
          ).trim()
        : ''
      const text =
        mark ||
        `${readVitalSlotNumber(record, bind.slotField) ?? ''}`
      if (mark) {
        // 圆框略小于半行高度，避免上下交错时溢出格子
        const r = Math.min(g.slotW * 0.32, rowH * 0.22, 6.5)
        svg.circle(cx, y, r, 'none', COLORS.red, 1)
        svg.text(text, cx, y, {
          align: 'center',
          color: COLORS.red,
          size: 8,
          bold: true,
        })
      } else {
        svg.text(text, cx, y, {
          align: 'center',
          color: COLORS.text,
        })
      }
      sequence++
    })
}

/** 疼痛评分区：0-10 分小网格，红色▲符号画点连线（参考图样式） */
function drawPainRow(
  svg: KonvaSurface,
  data: ITemperatureChartData,
  g: SheetGeometry,
  bind: BandFieldBind = resolvePainBind(null),
): void {
  const rowY = g.painRowY
  const rowH = LAYOUT.painRowHeight
  const pulseColRight = g.padding + LAYOUT.axisPulseWidth
  svg.rect(g.padding, rowY, g.gridX1 - g.padding, rowH, COLORS.gridBoundary)
  svg.line(
    g.padding + g.labelColW,
    rowY,
    g.padding + g.labelColW,
    rowY + rowH,
    COLORS.gridBoundary,
    0.9,
  )
  // 脉搏列/体温列分界竖线贯穿疼痛评分区（与主图刻度列贯通）
  svg.line(
    pulseColRight,
    rowY,
    pulseColRight,
    rowY + rowH,
    COLORS.gridBoundary,
    0.9,
  )
  // 分隔线：0/2/4/6/8/10 六条，与左侧刻度数字一一对应（标准图即按偶数分档）
  const painSteps = [2, 4, 6, 8]
  painSteps.forEach((step) => {
    const y = rowY + (1 - step / 10) * rowH
    svg.line(g.gridX0, y, g.gridX1, y, COLORS.gridMinor, 0.5)
  })
  // 刻度数字：10/8/6/4/2/0 自上而下等距，居中于体温刻度列；
  // 首末数字向栏内收缩，避免压顶/底边框线
  const numberX = pulseColRight + LAYOUT.axisTempWidth / 2
  for (let value = 10; value >= 0; value -= 2) {
    let y = rowY + (1 - value / 10) * rowH
    if (value === 10) y += 5
    else if (value === 0) y -= 5
    svg.text(`${value}`, numberX, y, {
      align: 'center',
      size: 8,
    })
  }
  // 时间档竖线（跨天界线红色与主图贯通）
  const totalSlots = DAY_COUNT * TIME_SLOTS.length
  for (let s = 1; s < totalSlots; s++) {
    const x = g.gridX0 + s * g.slotW
    const isDayBoundary = s % TIME_SLOTS.length === 0
    svg.line(
      x,
      rowY,
      x,
      rowY + rowH,
      isDayBoundary ? COLORS.red : COLORS.gridBoundary,
      isDayBoundary ? 1.1 : 0.8,
    )
  }
  // 标签：竖排“疼痛评分”，居中于脉搏刻度列（标准三测单样式）
  const titleSize = 10
  const titleTop = rowY + (rowH - 4 * (titleSize + 2)) / 2
  drawVerticalLabel(
    svg,
    '疼痛评分',
    g.padding + LAYOUT.axisPulseWidth / 2,
    titleTop,
    COLORS.text,
    titleSize,
  )
  // ▲ 符号画点 + 红线相连
  const painPoints = [...data.vitals]
    .map((record) => {
      const painRaw = readVitalSlotNumber(record, bind.slotField)
      if (
        painRaw == null ||
        record.dayIndex < 0 ||
        record.dayIndex >= DAY_COUNT ||
        record.slot < 0 ||
        record.slot >= TIME_SLOTS.length
      ) {
        return null
      }
      return {
        x: recordX(g, record),
        y: painY(rowY, rowH, painRaw),
      }
    })
    .filter((p): p is { x: number; y: number } => p != null)
    .sort((a, b) => a.x - b.x)
  for (let i = 1; i < painPoints.length; i++) {
    svg.line(
      painPoints[i - 1].x,
      painPoints[i - 1].y,
      painPoints[i].x,
      painPoints[i].y,
      COLORS.red,
      1.2,
      [],
      'round',
    )
  }
  painPoints.forEach((point) => {
    const r = 4.5
    svg.polygon(
      [
        [point.x, point.y - r],
        [point.x - r * 0.9, point.y + r * 0.7],
        [point.x + r * 0.9, point.y + r * 0.7],
      ],
      COLORS.red,
    )
  })
}
