import jsonata from 'jsonata'
import type {
  DataPanelTableBoxStyle,
  DataPanelTableCellRule,
  DataPanelTableRowRule,
  DataPanelTableStyle,
} from './types'

export type {
  DataPanelTableBoxStyle,
  DataPanelTableCellRule,
  DataPanelTableRowRule,
  DataPanelTableStyle,
} from './types'

const whenCache = new Map<string, ReturnType<typeof jsonata>>()

function compileWhen(expr: string) {
  const key = expr.trim()
  let c = whenCache.get(key)
  if (!c) {
    c = jsonata(key)
    whenCache.set(key, c)
  }
  return c
}

export async function evalStyleWhen(expr: string, input: unknown): Promise<boolean> {
  const raw = expr.trim()
  if (!raw) return false
  try {
    const v = await compileWhen(raw).evaluate(input)
    if (v == null || v === false || v === 0 || v === '') return false
    if (typeof v === 'string' && v.trim().toLowerCase() === 'false') return false
    return true
  } catch {
    return false
  }
}

export function parseBoxStyle(raw: unknown): DataPanelTableBoxStyle | undefined {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return undefined
  const o = raw as Record<string, unknown>
  const out: DataPanelTableBoxStyle = {}
  if (typeof o.background === 'string' && o.background.trim()) out.background = o.background.trim()
  if (typeof o.color === 'string' && o.color.trim()) out.color = o.color.trim()
  if (typeof o.fontSize === 'number' && Number.isFinite(o.fontSize)) out.fontSize = o.fontSize
  if (typeof o.fontWeight === 'number' || typeof o.fontWeight === 'string') {
    out.fontWeight = o.fontWeight
  }
  if (o.align === 'left' || o.align === 'center' || o.align === 'right') out.align = o.align
  return Object.keys(out).length ? out : undefined
}

export function parseTableStyleConfig(raw: unknown): DataPanelTableStyle | undefined {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return undefined
  const o = raw as Record<string, unknown>
  const out: DataPanelTableStyle = {}
  const header = parseBoxStyle(o.header)
  if (header) out.header = header
  if (o.columns && typeof o.columns === 'object' && !Array.isArray(o.columns)) {
    const cols: Record<string, DataPanelTableBoxStyle> = {}
    for (const [k, v] of Object.entries(o.columns as Record<string, unknown>)) {
      const key = k.trim()
      if (!key) continue
      const st = parseBoxStyle(v)
      if (st) cols[key] = st
    }
    if (Object.keys(cols).length) out.columns = cols
  }
  if (Array.isArray(o.rowRules)) {
    const rules: DataPanelTableRowRule[] = []
    for (const r of o.rowRules) {
      if (!r || typeof r !== 'object') continue
      const item = r as Record<string, unknown>
      const when = typeof item.when === 'string' ? item.when.trim() : ''
      const style = parseBoxStyle(item.style)
      if (!when || !style) continue
      rules.push({ when, style })
    }
    if (rules.length) out.rowRules = rules
  }
  if (Array.isArray(o.cellRules)) {
    const rules: DataPanelTableCellRule[] = []
    for (const r of o.cellRules) {
      if (!r || typeof r !== 'object') continue
      const item = r as Record<string, unknown>
      const column = typeof item.column === 'string' ? item.column.trim() : ''
      const when = typeof item.when === 'string' ? item.when.trim() : ''
      const style = parseBoxStyle(item.style)
      if (!column || !when || !style) continue
      rules.push({ column, when, style })
    }
    if (rules.length) out.cellRules = rules
  }
  return Object.keys(out).length ? out : undefined
}

/** 低 → 高叠：后者覆盖前者同名字段 */
export function mergeBoxStyles(
  ...parts: Array<DataPanelTableBoxStyle | null | undefined>
): DataPanelTableBoxStyle | undefined {
  const out: DataPanelTableBoxStyle = {}
  for (const p of parts) {
    if (!p) continue
    if (p.background != null) out.background = p.background
    if (p.color != null) out.color = p.color
    if (p.fontSize != null) out.fontSize = p.fontSize
    if (p.fontWeight != null) out.fontWeight = p.fontWeight
    if (p.align != null) out.align = p.align
  }
  return Object.keys(out).length ? out : undefined
}

export function boxStyleToCss(
  st: DataPanelTableBoxStyle | null | undefined,
): Record<string, string> | undefined {
  if (!st) return undefined
  const css: Record<string, string> = {}
  if (st.background) css.backgroundColor = st.background
  if (st.color) css.color = st.color
  if (st.fontSize != null) css.fontSize = `${st.fontSize}px`
  if (st.fontWeight != null) css.fontWeight = String(st.fontWeight)
  if (st.align) css.textAlign = st.align
  return Object.keys(css).length ? css : undefined
}

/** 行规则求值后合并（后写覆盖） */
export async function resolveRowStyle(
  style: DataPanelTableStyle | undefined,
  row: Record<string, unknown>,
): Promise<DataPanelTableBoxStyle | undefined> {
  if (!style?.rowRules?.length) return undefined
  let acc: DataPanelTableBoxStyle | undefined
  for (const rule of style.rowRules) {
    if (await evalStyleWhen(rule.when, { row })) {
      acc = mergeBoxStyles(acc, rule.style)
    }
  }
  return acc
}

/** 单元格：列 < 行 < 格（后写覆盖） */
export async function resolveCellStyle(
  style: DataPanelTableStyle | undefined,
  columnKey: string,
  row: Record<string, unknown>,
  rowStyle: DataPanelTableBoxStyle | undefined,
): Promise<DataPanelTableBoxStyle | undefined> {
  const col = style?.columns?.[columnKey]
  let cell: DataPanelTableBoxStyle | undefined
  if (style?.cellRules?.length) {
    const value = row[columnKey]
    for (const rule of style.cellRules) {
      if (rule.column !== columnKey) continue
      if (await evalStyleWhen(rule.when, { row, value, column: columnKey })) {
        cell = mergeBoxStyles(cell, rule.style)
      }
    }
  }
  return mergeBoxStyles(col, rowStyle, cell)
}
