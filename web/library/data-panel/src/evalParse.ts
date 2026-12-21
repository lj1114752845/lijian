import jsonata from 'jsonata'

/**
 * ECharts 文档：label 换行只能用真实 `'\n'`（不是字面两字符 \n）。
 * 库内 JSON/SQL 往返后 formatter 常变成字面「\n」，这里还原。
 */
function reviveEchartsNewlines(value: unknown): unknown {
  if (typeof value === 'string') {
    let s = value
    // 多轮：\\\\n → \\n → 真实换行
    while (s.includes('\\n')) s = s.replace(/\\n/g, '\n')
    return s
  }
  if (Array.isArray(value)) return value.map(reviveEchartsNewlines)
  if (value && typeof value === 'object') {
    const src = value as Record<string, unknown>
    const out: Record<string, unknown> = {}
    for (const key of Object.keys(src)) {
      out[key] = reviveEchartsNewlines(src[key])
    }
    return out
  }
  return value
}

const JSONATA_CACHE_MAX = 256
const jsonataCache = new Map<string, ReturnType<typeof jsonata>>()

/** 同表达式复用编译结果；超上限淘汰最旧条目。 */
export function compileJsonata(expr: string): ReturnType<typeof jsonata> {
  const hit = jsonataCache.get(expr)
  if (hit) {
    // 刷新 LRU：删后重插到末尾
    jsonataCache.delete(expr)
    jsonataCache.set(expr, hit)
    return hit
  }
  const compiled = jsonata(expr)
  jsonataCache.set(expr, compiled)
  if (jsonataCache.size > JSONATA_CACHE_MAX) {
    const oldest = jsonataCache.keys().next().value
    if (oldest != null) jsonataCache.delete(oldest)
  }
  return compiled
}

export async function evalChartParse(
  expression: string,
  input: { rows: Record<string, string>[]; args: string[] },
): Promise<Record<string, unknown>> {
  const expr = expression.trim()
  if (!expr) throw new Error('parse 不能为空')
  const out = await compileJsonata(expr).evaluate(input)
  if (out == null || typeof out !== 'object' || Array.isArray(out)) {
    throw new Error('数据解析产物须为对象（ECharts option）')
  }
  return reviveEchartsNewlines(out) as Record<string, unknown>
}

export interface DataPanelTableColumn {
  key: string
  title: string
  align?: 'left' | 'center' | 'right'
  flex?: number
}

export interface DataPanelTableModel {
  columns: DataPanelTableColumn[]
  rows: Record<string, unknown>[]
}

function asAlign(v: unknown): 'left' | 'center' | 'right' | undefined {
  if (v === 'left' || v === 'center' || v === 'right') return v
  return undefined
}

function asFlex(v: unknown): number | undefined {
  if (typeof v === 'number' && Number.isFinite(v) && v > 0) return v
  if (typeof v === 'string' && v.trim()) {
    const n = Number(v)
    if (Number.isFinite(n) && n > 0) return n
  }
  return undefined
}

function normalizeTable(raw: unknown): DataPanelTableModel {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    throw new Error('表格 parse 产物须为对象 { columns, rows }')
  }
  const o = raw as Record<string, unknown>
  if (!Array.isArray(o.columns)) {
    throw new Error('表格 parse 产物须含 columns 数组')
  }
  // JSONata 对空数组 $map 常省略 rows 键；缺省视为空表，避免看板空态报错
  const rowsRaw = o.rows == null ? [] : o.rows
  const columns: DataPanelTableColumn[] = []
  for (const c of o.columns) {
    if (!c || typeof c !== 'object') continue
    const col = c as Record<string, unknown>
    const key = typeof col.key === 'string' ? col.key.trim() : ''
    const title = typeof col.title === 'string' ? col.title : key
    if (!key) continue
    const flex = asFlex(col.flex)
    columns.push({
      key,
      title: title || key,
      ...(asAlign(col.align) ? { align: asAlign(col.align) } : {}),
      ...(flex != null ? { flex } : {}),
    })
  }
  if (!columns.length) throw new Error('表格 columns 不能为空')
  // JSONata：`[rows.{…}]` 多行时会多包一层；`rows.{…}` 单行时可能是对象而非数组
  const rows = coerceTableRows(rowsRaw)
  return { columns, rows }
}

function coerceTableRows(raw: unknown): Record<string, unknown>[] {
  const out: Record<string, unknown>[] = []
  const push = (r: unknown) => {
    if (!r || typeof r !== 'object' || Array.isArray(r)) return
    out.push(r as Record<string, unknown>)
  }
  if (raw == null) return out
  if (!Array.isArray(raw)) {
    push(raw)
    return out
  }
  for (const r of raw) {
    if (Array.isArray(r)) {
      for (const inner of r) push(inner)
      continue
    }
    push(r)
  }
  return out
}

export async function evalTableParse(
  expression: string,
  input: { rows: Record<string, string>[]; args: string[] },
): Promise<DataPanelTableModel> {
  const expr = expression.trim()
  if (!expr) throw new Error('parse 不能为空')
  const out = await compileJsonata(expr).evaluate(input)
  return normalizeTable(out)
}

export function flexWidths(cols: DataPanelTableColumn[]): string[] {
  const weights = cols.map((c) => (c.flex != null && c.flex > 0 ? c.flex : 1))
  const sum = weights.reduce((a, b) => a + b, 0) || cols.length || 1
  return weights.map((w) => `${((w / sum) * 100).toFixed(4)}%`)
}
