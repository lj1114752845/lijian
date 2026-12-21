import type { SheetItem } from '../entities/meta/SheetItem'
import type { ApiExecutor, ConfirmHandler, CrossSheetData, ServerSqlExecutor } from '../types/adapters'
import type { FieldValue, RecordDetails } from '../types/record'
import type { SelfChange } from '../types/selfChange'
import type { ScriptContextInfo, ScriptKind } from '../types/runtime'
import { logger } from '../utils/logger'
import { detectDialect, stripJsPrefix, stripSerSqlPrefix } from './dialect'
import { normalizeSelfChanges, runJsScript } from './js/runner'
import type { JsRunnerDeps } from './js/runner'
import {
  rowToChanges,
  rowToOption,
  runSqlOptions,
  runSqlTemplate,
  getSqlDb,
  pushSqlRuntimeState,
  restoreSqlRuntimeState,
  rewriteTemplateSql,
} from './sql'
import {
  normalizeDataSourcePayload,
  resolveDataProp,
  type DataSourceBag,
} from '../runtime/dataBag'
import {
  buildScriptCacheKey,
  getScriptCache,
  isScriptCacheSessionActive,
  setScriptCache,
} from './scriptCache'
import type { ScriptDialect } from '../types/runtime'

/**
 * 脚本执行门面：按 kind（optionSource / preload / uiExpr / dataExpr）
 * 与方言（JS: 前缀 / SELECT / SerSQL: 前缀路由服务器）分发。
 * 单条脚本执行失败只告警降级，不炸整链。
 *
 * DataSource.dataExpr：返回属性袋（写入 $Data），不走 SelfChange。
 */

export interface ScriptRunnerDeps {
  getFieldValue(code: string): FieldValue
  getFieldsSnapshot(): RecordDetails
  param: Record<string, unknown>
  /** $Data 根（源码 → 属性对象） */
  getDataBag(): Record<string, DataSourceBag | null | undefined>
  /** 脚本执行时刻的上下文（惰性求值：patientId/visitId/recordTime/recordId/status 实时读取） */
  getContext(): ScriptContextInfo
  crossSheetData: CrossSheetData
  confirm?: ConfirmHandler
  api?: ApiExecutor
  /** 服务器 SQL 执行器（SerSQL 路由；宿主注入） */
  serverSql?: ServerSqlExecutor
}

export interface ScriptRunResult {
  /** 归一化后的自写变更集 */
  changes: SelfChange[]
  /** option_source 脚本的原始返回（选项数组）；DataSource 为属性袋 */
  rawResult: unknown
}

const UI_KEYS = new Set(['visible', 'required', 'readonly', 'style'])
const DATA_KEYS = new Set(['value', 'text', 'additionalText', 'score'])

const SCOPE: Partial<Record<ScriptKind, Set<string>>> = {
  uiExpr: UI_KEYS,
  preload: DATA_KEYS,
  dataExpr: DATA_KEYS,
}

function filterChanges(kind: ScriptKind, itemCode: string, changes: SelfChange[]): SelfChange[] {
  const scope = SCOPE[kind]
  if (!scope) return changes
  const filtered: SelfChange[] = []
  for (const c of changes) {
    if (scope.has(c.key)) {
      filtered.push(c)
    } else {
      logger.warn(
        `[script] change key "${c.key}" not allowed in ${kind} script of field ${itemCode}, dropped`,
      )
    }
  }
  return filtered
}

export class ScriptRunner {
  private readonly deps: ScriptRunnerDeps
  /** 单次 run 内复用，避免缓存 key 与 SQL/JS 执行各深拷一次 */
  private dataBagSnap: Record<string, DataSourceBag | null | undefined> | null = null

  constructor(deps: ScriptRunnerDeps) {
    this.deps = deps
  }

  /**
   * 按 item 的 kind 执行脚本。
   * 表格 init 缓存会话激活时：同入参命中则跳过真执行。
   */
  async run(item: SheetItem, kind: ScriptKind): Promise<ScriptRunResult> {
    const script = item.getScript(kind)
    if (!script) return { changes: [], rawResult: null }

    const dialect = detectDialect(script)
    if (!dialect) return { changes: [], rawResult: null }

    const dataBag = this.deps.getDataBag()
    this.dataBagSnap = dataBag
    try {
      if (isScriptCacheSessionActive()) {
        const key = buildScriptCacheKey({
          kind,
          dialect,
          script,
          itemCode: item.code,
          controlType: item.controlType,
          param: this.deps.param,
          fields: this.deps.getFieldsSnapshot(),
          dataBag,
          crossSheetData: this.deps.crossSheetData,
          context: this.deps.getContext(),
          dependencyTokens: item.getTriggerFields(),
        })
        const hit = getScriptCache(key)
        if (hit) return hit
        const result = await this.runUncached(item, kind, script, dialect)
        setScriptCache(key, result)
        return result
      }

      return await this.runUncached(item, kind, script, dialect)
    } finally {
      this.dataBagSnap = null
    }
  }

  private async runUncached(
    item: SheetItem,
    kind: ScriptKind,
    script: string,
    dialect: ScriptDialect,
  ): Promise<ScriptRunResult> {
    const asDataSource = item.controlType === 'DataSource' && kind === 'dataExpr'

    // SerSQL 路由：服务器执行（对外接口 ServerSqlExecutor，特殊参数上下文随 SQL 传出）
    if (dialect === 'serSql') {
      if (!this.deps.serverSql) {
        logger.warn(`[script] SerSQL without ServerSqlExecutor injected: ${item.code}`)
        return { changes: [], rawResult: null }
      }
      try {
        const rows = await this.deps.serverSql.query(stripSerSqlPrefix(script), {
          params: this.deps.param,
          fields: this.deps.getFieldsSnapshot(),
          crossSheetData: this.deps.crossSheetData,
        })
        if (kind === 'optionSource') {
          return { changes: [], rawResult: rows.map(rowToOption) }
        }
        if (asDataSource) {
          const bag = rows[0] ? normalizeDataSourcePayload(rows[0]) : null
          return { changes: [], rawResult: bag }
        }
        return {
          changes: filterChanges(kind, item.code, rows.flatMap(rowToChanges)),
          rawResult: null,
        }
      } catch (err) {
        logger.warn(`[script] SerSQL of field ${item.code} failed:`, err)
        return { changes: [], rawResult: null }
      }
    }

    try {
      if (kind === 'optionSource') {
        if (dialect === 'sql') {
          return {
            changes: [],
            rawResult: await runSqlOptions(script, this.sqlState()),
          }
        }
        return {
          changes: [],
          rawResult: await runJsScript(stripJsPrefix(script), item.code, this.jsDeps()),
        }
      }

      if (dialect === 'sql') {
        if (asDataSource) {
          const rows = await this.runSqlRows(script)
          const bag = rows[0] ? normalizeDataSourcePayload(rows[0]) : null
          return { changes: [], rawResult: bag }
        }
        return {
          changes: filterChanges(
            kind,
            item.code,
            await runSqlTemplate(script, this.sqlState()),
          ),
          rawResult: null,
        }
      }
      const result = await runJsScript(stripJsPrefix(script), item.code, this.jsDeps())
      if (asDataSource) {
        return { changes: [], rawResult: normalizeDataSourcePayload(result) }
      }
      return {
        changes: filterChanges(kind, item.code, normalizeSelfChanges(result)),
        rawResult: result,
      }
    } catch (err) {
      logger.warn(`[script] ${kind} script of field ${item.code} failed:`, err)
      return { changes: [], rawResult: null }
    }
  }

  private sqlState() {
    // 单次 run 已快照；单条 SQL 内多次 DATA() 共用同一袋
    const dataBag = this.dataBagSnap ?? this.deps.getDataBag()
    return {
      getItemField: (code: string, attr: 'value' | 'text' | 'additionalText' | 'score') => {
        const cell = this.deps.getFieldValue(code)
        if (!cell) return null
        if (attr === 'score') return cell.score ?? 0
        return cell[attr] ?? null
      },
      getParam: (name: string) => {
        const v = this.deps.param[name]
        if (v === undefined || v === null) return null
        return typeof v === 'number' || typeof v === 'string' ? v : String(v)
      },
      getCross: (sheet: string, field: string) =>
        this.deps.crossSheetData[sheet]?.[field]?.value ?? null,
      getSheetScore: () => this.deps.getContext().score ?? 0,
      getData: (source: string, prop: string, attr?: string | null) => {
        const v = resolveDataProp(dataBag, source, prop, attr)
        if (v === undefined || v === null) return null
        // 数组原样交给 SQL DATA()→toScalar→JSON，供 $sum/$join 还原
        if (Array.isArray(v)) return v
        if (typeof v === 'number' || typeof v === 'string') return v
        return String(v)
      },
    }
  }

  private async runSqlRows(sqlText: string): Promise<Record<string, unknown>[]> {
    const db = await getSqlDb()
    const prev = pushSqlRuntimeState(this.sqlState())
    try {
      const stmt = db.prepare(rewriteTemplateSql(sqlText))
      try {
        const rows: Record<string, unknown>[] = []
        while (stmt.step()) {
          rows.push(stmt.getAsObject() as Record<string, unknown>)
        }
        return rows
      } finally {
        stmt.free()
      }
    } finally {
      restoreSqlRuntimeState(prev)
    }
  }

  private jsDeps(): JsRunnerDeps {
    const dataRoot = this.dataBagSnap ?? this.deps.getDataBag()
    return {
      getFieldValue: (code) => this.deps.getFieldValue(code),
      getFieldsSnapshot: () => this.deps.getFieldsSnapshot(),
      param: this.deps.param,
      data: dataRoot,
      ctx: {
        context: this.deps.getContext(),
        fields: this.deps.getFieldsSnapshot(),
        param: this.deps.param,
      },
      utils: {
        confirm: (message) => this.deps.confirm?.(message) ?? Promise.resolve(false),
        api: this.deps.api ?? {
          get: () => Promise.reject(new Error('[sheet-core] no ApiExecutor injected by host')),
          post: () => Promise.reject(new Error('[sheet-core] no ApiExecutor injected by host')),
        },
      },
      crossSheetData: this.deps.crossSheetData,
    }
  }
}
