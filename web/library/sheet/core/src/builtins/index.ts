/**
 * 内置函数（文档 5.9），供 SQL 模板与 JS 脚本调用。
 * 全部为纯函数，不依赖 DOM。数值口径与 Data.json 0140 脚本保持一致。
 */

export type BuiltinFn = (...args: unknown[]) => unknown

/** 日期格式补零 */
function pad2(n: number): string {
  return n < 10 ? `0${n}` : String(n)
}

/** 本地时区格式化：YYYY-MM-DD HH:mm:ss（缺省省略时分秒） */
export function formatDateTime(d: Date, withTime = true): string {
  const date = `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`
  if (!withTime) return date
  return `${date} ${pad2(d.getHours())}:${pad2(d.getMinutes())}:${pad2(d.getSeconds())}`
}

function toDate(value: unknown): Date | null {
  if (value instanceof Date) return new Date(value.getTime())
  if (typeof value === 'number') return new Date(value)
  if (typeof value === 'string') {
    const d = new Date(value)
    return Number.isNaN(d.getTime()) ? null : d
  }
  return null
}

/** 当前时间，ISO 形态字符串（本地时区，无毫秒） */
function now(): string {
  const d = new Date()
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}T${pad2(d.getHours())}:${pad2(d.getMinutes())}:${pad2(d.getSeconds())}`
}

/** 格式化日期：$formatDate(date, 'YYYY-MM-DD HH:mm:ss')，YYYY/MM/DD/HH/mm/ss 为替换标记 */
function formatDate(date: unknown, format?: unknown): string | null {
  const d = toDate(date)
  if (!d) return null
  const tokens: Record<string, string> = {
    YYYY: String(d.getFullYear()),
    MM: pad2(d.getMonth() + 1),
    DD: pad2(d.getDate()),
    HH: pad2(d.getHours()),
    mm: pad2(d.getMinutes()),
    ss: pad2(d.getSeconds()),
  }
  const fmt = typeof format === 'string' && format ? format : 'YYYY-MM-DD HH:mm:ss'
  return fmt.replace(/YYYY|MM|DD|HH|mm|ss/g, (m) => tokens[m] ?? m)
}

/** 日期加天数：保留输入形态（纯日期→YYYY-MM-DD，否则→YYYY-MM-DDTHH:mm:ss） */
function addDays(date: unknown, days: unknown): string | null {
  const d = toDate(date)
  if (!d) return null
  d.setDate(d.getDate() + (typeof days === 'number' ? days : Number(days) || 0))
  const dateOnly = typeof date === 'string' && !/[T ]/.test(date)
  return dateOnly ? formatDateTime(d, false) : formatDateTime(d, true).replace(' ', 'T')
}

function toNum(v: unknown): number {
  const n = typeof v === 'number' ? v : Number.parseFloat(String(v ?? ''))
  return Number.isFinite(n) ? n : 0
}

/** 是否为有效数值 */
function isNum(v: unknown): boolean {
  return typeof v === 'number' ? Number.isFinite(v) : v !== null && v !== undefined && v !== '' && Number.isFinite(Number.parseFloat(String(v)))
}

/**
 * 摊平参数：数组展开；SQL 轨 DATA() 对数组会 JSON.stringify，此处还原。
 * 不再按逗号拆普通字符串（避免文案误拆）。
 */
function flattenArgs(args: unknown[]): unknown[] {
  const out: unknown[] = []
  for (const a of args) {
    if (Array.isArray(a)) {
      out.push(...flattenArgs(a))
      continue
    }
    if (typeof a === 'string') {
      const t = a.trim()
      if (t.startsWith('[') && t.endsWith(']')) {
        try {
          const parsed = JSON.parse(t) as unknown
          if (Array.isArray(parsed)) {
            out.push(...flattenArgs(parsed))
            continue
          }
        } catch {
          /* 当普通字符串 */
        }
      }
    }
    out.push(a)
  }
  return out
}

function sum(...args: unknown[]): number {
  let total = 0
  for (const v of flattenArgs(args)) {
    if (!isNum(v)) continue
    total += toNum(v)
  }
  return total
}

function avg(...args: unknown[]): number {
  const nums = flattenArgs(args).filter(isNum).map(toNum)
  if (nums.length === 0) return 0
  let total = 0
  for (const v of nums) total += v
  return total / nums.length
}

function max(...args: unknown[]): number | null {
  const nums = flattenArgs(args).filter(isNum).map(toNum)
  if (nums.length === 0) return null
  return Math.max(...nums)
}

function min(...args: unknown[]): number | null {
  const nums = flattenArgs(args).filter(isNum).map(toNum)
  if (nums.length === 0) return null
  return Math.min(...nums)
}

/**
 * 拼接列表。`$join($Data.表.列.text)` 或 `$join($Data.表.列.text, '、')`（三层 `$Data.表.列` = `.value`）。
 * 跳过 null / undefined / ''；默认分隔符顿号。
 */
function join(list: unknown, separator?: unknown): string {
  const sep = separator === undefined || separator === null ? '、' : String(separator)
  return flattenArgs([list])
    .filter((v) => v !== null && v !== undefined && v !== '')
    .map((v) => String(v))
    .join(sep)
}

function round(num: unknown, decimals: unknown): number {
  const d = typeof decimals === 'number' ? decimals : Number(decimals) || 0
  const p = 10 ** d
  return Math.round(toNum(num) * p) / p
}

function iif(condition: unknown, trueVal: unknown, falseVal: unknown): unknown {
  return condition ? trueVal : falseVal
}

/** 返回第一个非空值（null/undefined/'' 视为空） */
function coalesce(...args: unknown[]): unknown {
  for (const v of args) {
    if (v !== null && v !== undefined && v !== '') return v
  }
  return null
}

function concat(...args: unknown[]): string {
  return flattenArgs(args)
    .map((v) => (v === null || v === undefined ? '' : String(v)))
    .join('')
}

function contains(str: unknown, substr: unknown): boolean {
  return String(str ?? '').includes(String(substr ?? ''))
}

function substr(str: unknown, start: unknown, length?: unknown): string {
  const s = String(str ?? '')
  const from = typeof start === 'number' ? start : Number(start) || 0
  return typeof length === 'number' ? s.substring(from, from + length) : s.substring(from)
}

/** BMI：round(体重 / (身高cm/100)², 1)；参数无效返回 null */
function calcBMI(height: unknown, weight: unknown): number | null {
  const h = toNum(height)
  const w = toNum(weight)
  if (h <= 0 || w <= 0) return null
  return round(w / ((h / 100) * (h / 100)), 1)
}

/** BMI 分类（口径与 0140 脚本一致）：<18.5 偏瘦 / <24 正常 / <28 超重 / 其余 肥胖 */
function bmiCategory(bmi: unknown): string {
  const num = toNum(bmi)
  if (num < 18.5) return '偏瘦'
  if (num < 24) return '正常'
  if (num < 28) return '超重'
  return '肥胖'
}

/** 风险等级（口径与 0140 脚本一致）：≤9 极高危 / ≤12 高危 / ≤18 中危 / 其余 低危 */
function riskLevel(score: unknown): string {
  const num = toNum(score)
  if (num <= 9) return '极高危'
  if (num <= 12) return '高危'
  if (num <= 18) return '中危'
  return '低危'
}

/** 内置函数注册表（$now / $formatDate / ... 按名查找） */
export const builtins: Record<string, BuiltinFn> = {
  now,
  formatDate,
  addDays,
  sum,
  avg,
  max,
  min,
  join,
  round,
  iif,
  coalesce,
  concat,
  contains,
  substr,
  calcBMI,
  bmiCategory,
  riskLevel,
}
