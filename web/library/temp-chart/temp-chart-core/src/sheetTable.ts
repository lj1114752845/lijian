/**
 * 统一表格积木：日眉 / 底栏共用。
 * - 表级 rowHeight；行级 heightMul、role、bind、label
 * - 一律按布局子行展示（不再因绑定字段缺失藏行）
 * - 有行但某日格为空 → 仍显示行，空格画斜线
 */

import { COLORS, DAY_COUNT, LAYOUT } from './constant'
import { addDays, formatDate, parseDate } from './dateUtil'
import type { SheetGeometry } from './geometry'
import { Box } from './layout/Box'
import type { KonvaSurface } from './konvaSurface'
import type { LayoutStructureNode } from './structure'
import type {
  BottomDayCell,
  ITemperatureBottomData,
  ITemperatureChartData,
  ITemperaturePatient,
} from './types'

function normalizeDayParts(raw: BottomDayCell | undefined | null): string[] {
  if (raw == null) return []
  if (Array.isArray(raw)) {
    // 保留空串占位，避免宿主按固定时点传空位时左移错档；
    // 全空数组等同无数据 → [] → 画斜线（与标量 '' 一致）
    const parts = raw.map((s) => String(s).trim())
    if (parts.length === 0 || parts.every((s) => s === '')) return []
    return parts
  }
  const s = String(raw).trim()
  return s ? [s] : []
}

/** 日眉/底栏日格文案；有 weekDates 时按列日历日推算日期/住院日/手术日 */
export function resolveDayCellParts(
  data: ITemperatureChartData,
  role: TableRowRole,
  bind: string,
): Array<string[] | null> {
  return dayCellParts(data, role, bind)
}

function dayCellParts(
  data: ITemperatureChartData,
  role: TableRowRole,
  bind: string,
): Array<string[] | null> {
  const key = bind.trim()
  const out: Array<string[] | null> = []

  if (role === 'value') {
    const series =
      (data.bottom?.[key as keyof ITemperatureBottomData] as
        | Record<number, BottomDayCell>
        | undefined) || {}
    for (let day = 0; day < DAY_COUNT; day++) {
      const parts = normalizeDayParts(series[day])
      out.push(parts.length ? parts : null)
    }
    return out
  }

  const weekDates = data.weekDates
  /** 一旦提供 weekDates，列日历只信它（不足 7 天的列留空），避免与入院日混用错位 */
  const useWeekDates = Array.isArray(weekDates) && weekDates.length > 0
  const admissionField =
    role === 'date' || role === 'hospitalDay' ? key || 'admissionDate' : 'admissionDate'
  const admissionText =
    admissionField in data.patient
      ? patientField(data.patient, admissionField)
      : data.patient.admissionDate
  const admission = parseDate(admissionText)

  let surgery: Date | null = null
  if (role === 'surgeryDay') {
    let surgeryText = ''
    if (!key || key === 'surgeryDate') surgeryText = data.surgeryDate || ''
    else if (key.startsWith('patient.')) {
      surgeryText = patientField(data.patient, key.slice('patient.'.length))
    } else {
      // 非 surgeryDate / patient.* 的 bind：按 data 上同名键读
      surgeryText =
        key in data
          ? String((data as unknown as Record<string, unknown>)[key] ?? '')
          : data.surgeryDate || ''
    }
    surgery = parseDate(surgeryText)
  }

  for (let day = 0; day < DAY_COUNT; day++) {
    const colDate =
      useWeekDates && weekDates![day] != null
        ? parseDate(weekDates![day]!)
        : null
    const column = useWeekDates
      ? colDate
      : colDate ?? (admission ? addDays(admission, day) : null)
    if (!column) {
      out.push(null)
      continue
    }
    if (role === 'date') {
      out.push([formatDate(column)])
    } else if (role === 'hospitalDay') {
      if (!admission) {
        out.push(null)
      } else {
        const diff = Math.round(
          (column.getTime() - admission.getTime()) / 86400000,
        )
        out.push([`${diff + 1}`])
      }
    } else if (role === 'surgeryDay') {
      if (!surgery) {
        out.push(null)
      } else {
        const diff = Math.round(
          (column.getTime() - surgery.getTime()) / 86400000,
        )
        out.push(diff >= 0 ? [`${diff}`] : null)
      }
    } else {
      out.push(null)
    }
  }
  return out
}
export type TableRowRole = 'date' | 'hospitalDay' | 'surgeryDay' | 'value'

export const TABLE_ROW_ROLE_OPTIONS: Array<{ label: string; value: string }> = [
  { label: '日期（推算）', value: 'date' },
  { label: '住院日数（推算）', value: 'hospitalDay' },
  { label: '手术日数（推算）', value: 'surgeryDay' },
  { label: '日格取值', value: 'value' },
]

export interface ResolvedTableRow {
  id: string
  label: string
  role: TableRowRole
  bind: string
  heightMul: number
  /** 本行像素高 = baseRowHeight × heightMul */
  height: number
}

export function parseTableRowRole(raw: unknown): TableRowRole {
  const s = String(raw ?? '').trim()
  if (s === 'date' || s === 'hospitalDay' || s === 'surgeryDay' || s === 'value') {
    return s
  }
  return 'value'
}

export function rowHeightMulOf(props?: Record<string, string | number | boolean> | null): number {
  const m = props?.heightMul
  const n = typeof m === 'number' ? m : Number(m)
  if (!Number.isFinite(n)) return 1
  return Math.max(1, Math.min(4, Math.round(n)))
}

export function tableBaseRowHeight(
  props?: Record<string, string | number | boolean> | null,
): number {
  const h = props?.rowHeight
  const n = typeof h === 'number' ? h : Number(h)
  if (Number.isFinite(n) && n >= 12) return Math.round(n)
  return LAYOUT.bottomRowHeight
}

function patientField(
  patient: ITemperaturePatient,
  key: string,
): string {
  if (key && key in patient) {
    return String(patient[key as keyof ITemperaturePatient] || '')
  }
  return ''
}

/**
 * 从表节点解析可见行（须配置 tableRow 子节点）。
 * 一律按布局展示，不再因无数据隐藏行。
 */
export function resolveVisibleTableRows(
  node: LayoutStructureNode,
  _data: ITemperatureChartData,
): ResolvedTableRow[] {
  const baseH = tableBaseRowHeight(node.props)
  const childRows = (node.children ?? []).filter((c) => c.type === 'tableRow')
  if (childRows.length === 0) return []

  return childRows.map((c) => ({
    id: c.id,
    label: String(c.props?.label ?? c.name ?? ''),
    role: parseTableRowRole(c.props?.role),
    bind: String(c.props?.bind ?? ''),
    heightMul: rowHeightMulOf(c.props),
    height: baseH * rowHeightMulOf(c.props),
  }))
}

/** 表格内容总高（无可见行时为 0） */
export function measureSheetTableHeight(
  node: LayoutStructureNode,
  data: ITemperatureChartData,
): number {
  const rows = resolveVisibleTableRows(node, data)
  return rows.reduce((sum, r) => sum + r.height, 0)
}

/**
 * 绘制统一表格。tableY 取当前 band 锚点（bindBandY 后各 Y 相同）。
 * 日格若为数组：按元素个数均分（3→3 格，4→4 格）。
 * nodeBoxes：写入各 tableRow 的选中框，供布局树联动高亮。
 */
export function paintSheetTable(
  svg: KonvaSurface,
  data: ITemperatureChartData,
  g: SheetGeometry,
  node: LayoutStructureNode,
  opts?: { nodeBoxes?: Map<string, Box> },
): number {
  const rows = resolveVisibleTableRows(node, data)
  if (rows.length === 0) return 0

  const tableX = g.padding
  const tableW = g.gridX1 - tableX
  const tableY = g.dayMetaY
  const tableH = rows.reduce((sum, r) => sum + r.height, 0)

  svg.rect(tableX, tableY, tableW, tableH, COLORS.gridBoundary)

  let yCursor = tableY
  for (let i = 0; i < rows.length; i++) {
    const row = rows[i]!
    opts?.nodeBoxes?.set(row.id, new Box(tableX, yCursor, tableW, row.height))
    if (i > 0) {
      svg.line(
        tableX,
        yCursor,
        tableX + tableW,
        yCursor,
        COLORS.gridBoundary,
        0.9,
      )
    }
    yCursor += row.height
  }

  svg.line(
    tableX + g.labelColW,
    tableY,
    tableX + g.labelColW,
    tableY + tableH,
    COLORS.gridBoundary,
    0.9,
  )
  for (let day = 1; day < DAY_COUNT; day++) {
    const x = g.gridX0 + day * g.dayW
    svg.line(x, tableY, x, tableY + tableH, COLORS.red, 1.1)
  }

  yCursor = tableY
  for (const row of rows) {
    const cy = yCursor + row.height / 2
    svg.text(row.label, tableX + g.labelColW / 2, cy, {
      size: 10,
      align: 'center',
    })
    const cells = dayCellParts(data, row.role, row.bind)
    for (let day = 0; day < DAY_COUNT; day++) {
      const dayLeft = g.gridX0 + day * g.dayW
      const dayRight = dayLeft + g.dayW
      const parts = cells[day]
      if (parts == null || parts.length === 0) {
        svg.line(
          dayLeft + 3,
          yCursor + 3,
          dayRight - 3,
          yCursor + row.height - 3,
          COLORS.slash,
          1,
        )
        continue
      }
      const n = parts.length
      const subW = (dayRight - dayLeft) / n
      for (let si = 1; si < n; si++) {
        const sx = dayLeft + subW * si
        svg.line(sx, yCursor, sx, yCursor + row.height, COLORS.gridBoundary, 0.7)
      }
      const pad = 2
      const fontSize = n > 2 ? 9 : 11
      for (let si = 0; si < n; si++) {
        const cellX = dayLeft + subW * si + pad
        const cellY = yCursor + pad
        const cellW = Math.max(0, subW - pad * 2)
        const cellH = Math.max(0, row.height - pad * 2)
        svg.textInBox(parts[si]!, cellX, cellY, cellW, cellH, {
          align: 'center',
          size: fontSize,
          wrap: 'char',
        })
      }
    }
    yCursor += row.height
  }

  return tableH
}
