import type { Database, SqlJsStatic } from 'sql.js'

import { builtins } from '../../builtins'
import { logger } from '../../utils/logger'

/**
 * sql.js（SQLite 纯 JS / asm.js 构建）执行引擎。
 *
 * - 使用 sql-asm.js：官方纯 JavaScript 构建，无 .wasm（打进 @sheet/core）
 * - 惰性单例初始化（initSqlJs 为异步）
 */

// 静态引入，由 Vite lib 构建内联进 dist（约 1.3MB 源码，压缩后整体 ~2–3MB）
import sqlAsmNs from 'sql.js/dist/sql-asm.js'

import type { FieldAttr } from '../../types/record'

export interface SqlRuntimeState {
  getItemField(code: string, attr: FieldAttr): string | number | null
  getParam(name: string): string | number | null
  getCross(sheet: string, field: string): string | null
  /** 文书总分（$Score） */
  getSheetScore(): number
  /**
   * $Data.源.属性 或 $Data.表.列[.value|text|score]。
   * 缺 attr 时 TableSheet 列袋返回 `.value`；数组由 DATA() JSON 序列化供 $sum/$join。
   */
  getData(source: string, prop: string, attr?: string | null): unknown
}

type InitFn = (config?: Record<string, unknown>) => Promise<SqlJsStatic>

/**
 * sql-asm.js 的 UMD 导出形态随运行环境不同；逐层探测拿到 initSqlJs。
 */
function resolveInitFn(sqlAsmNs: Record<string, unknown>): InitFn {
  const candidates = [
    sqlAsmNs.Module,
    sqlAsmNs.default,
    (sqlAsmNs.default as Record<string, unknown> | undefined)?.default,
  ]
  for (const candidate of candidates) {
    if (typeof candidate === 'function') return candidate as InitFn
  }
  throw new Error('[sql-engine] initSqlJs not found in sql.js/dist/sql-asm.js exports')
}

let db: Database | null = null
let initPromise: Promise<Database> | null = null

let runtimeState: SqlRuntimeState = {
  getItemField: () => null,
  getParam: () => null,
  getCross: () => null,
  getSheetScore: () => 0,
  getData: () => null,
}

/** 更新模板脚本执行时的运行时状态（字段值/参数/跨文书） */
export function setSqlRuntimeState(state: SqlRuntimeState): void {
  runtimeState = state
}

/** 挂载 runtime，返回旧值供 finally 还原（嵌套/并发安全） */
export function pushSqlRuntimeState(state: SqlRuntimeState): SqlRuntimeState {
  const prev = runtimeState
  runtimeState = state
  return prev
}

export function restoreSqlRuntimeState(prev: SqlRuntimeState): void {
  runtimeState = prev
}

function toScalar(v: unknown): string | number | null {
  if (v === undefined || v === null) return null
  if (typeof v === 'number' || typeof v === 'string') return v
  // 数组：JSON 字符串，供 $sum/$join 等 flattenArgs 还原
  if (Array.isArray(v)) {
    try {
      return JSON.stringify(v)
    } catch {
      return null
    }
  }
  return String(v)
}

function variadic(fn: (...args: unknown[]) => unknown): (...args: unknown[]) => unknown {
  Object.defineProperty(fn, 'length', { value: -1 })
  return fn
}

function mapItemAttr(attr: string): FieldAttr {
  const a = attr.toLowerCase()
  if (a === 'text') return 'text'
  if (a === 'additionaltext') return 'additionalText'
  if (a === 'score') return 'score'
  return 'value'
}

function registerFunctions(database: Database): void {
  const fns: Record<string, (...args: unknown[]) => unknown> = {
    ITEM_FIELD: (code, attr) =>
      toScalar(runtimeState.getItemField(String(code ?? ''), mapItemAttr(String(attr ?? '')))),
    CROSS_FIELD: (sheet, field) => toScalar(runtimeState.getCross(String(sheet ?? ''), String(field ?? ''))),
    PARAM: (name) => toScalar(runtimeState.getParam(String(name ?? ''))),
    DATA: variadic((...args: unknown[]) => {
      const source = String(args[0] ?? '')
      const prop = String(args[1] ?? '')
      const attr = args.length >= 3 ? String(args[2] ?? '') : null
      return toScalar(runtimeState.getData(source, prop, attr))
    }),
    SHEET_SCORE: () => runtimeState.getSheetScore(),
    F_NOW: () => builtins.now(),
    F_FORMAT_DATE: (d, f) => builtins.formatDate(d, f),
    F_ADD_DAYS: (d, n) => builtins.addDays(d, n),
    F_SUM: variadic((...a) => builtins.sum(...a)),
    F_AVG: variadic((...a) => builtins.avg(...a)),
    F_MAX: variadic((...a) => builtins.max(...a)),
    F_MIN: variadic((...a) => builtins.min(...a)),
    F_JOIN: (list, sep) => builtins.join(list, sep),
    F_ROUND: (n, d) => builtins.round(n, d),
    F_IIF: (c, t, f) => builtins.iif(c, t, f),
    F_COALESCE: variadic((...a) => builtins.coalesce(...a)),
    F_CONCAT: variadic((...a) => builtins.concat(...a)),
    F_CONTAINS: (s, sub) => builtins.contains(s, sub),
    F_SUBSTR: (s, st, len) => builtins.substr(s, st, len),
    F_CALC_BMI: (h, w) => builtins.calcBMI(h, w),
    F_BMI_CATEGORY: (b) => builtins.bmiCategory(b),
    F_RISK_LEVEL: (s) => builtins.riskLevel(s),
  }
  for (const [name, fn] of Object.entries(fns)) {
    database.create_function(name, fn)
  }
}

/** 获取共享数据库实例（惰性初始化） */
export async function getSqlDb(): Promise<Database> {
  if (db) return db
  if (!initPromise) {
    initPromise = (async () => {
      const initSqlJs = resolveInitFn(sqlAsmNs as unknown as Record<string, unknown>)
      const SQL = await initSqlJs()
      const database = new SQL.Database()
      registerFunctions(database)
      db = database
      return database
    })().catch((err) => {
      initPromise = null
      logger.warn('[sql-engine] init failed:', err)
      throw err
    })
  }
  return initPromise
}
