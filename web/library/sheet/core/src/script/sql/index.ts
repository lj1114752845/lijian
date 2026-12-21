import { SheetItemOption } from '../../entities/meta/SheetItemOption'
import { canonicalizeChangeKey, normalizeChangeValue } from '../../types/selfChange'
import type { SelfChange } from '../../types/selfChange'
import { logger } from '../../utils/logger'
import { toFlag } from '../../utils/extBool'
import { rewriteTemplateSql } from './rewrite'
import { getSqlDb, pushSqlRuntimeState, restoreSqlRuntimeState } from './sqlEngine'
import type { SqlRuntimeState } from './sqlEngine'

/**
 * SQL 脚本门面（纯库模式）：
 * - runSqlTemplate：模板脚本（preload/uiExpr/dataExpr）——方言改写后交内部 sql.js 执行；
 *   结果行与 JS 同构：列名=属性名（SELECT 0 AS visible, 'x' AS value）；
 *   单条模板出错整条降级跳过
 * - runSqlOptions：选项行查询（optionSource）——内部 sql.js；传 SqlRuntimeState 才可读 @Item
 */

export type { SqlRuntimeState }
export {
  getSqlDb,
  setSqlRuntimeState,
  pushSqlRuntimeState,
  restoreSqlRuntimeState,
} from './sqlEngine'
export { rewriteTemplateSql } from './rewrite'

const EMPTY_RUNTIME: SqlRuntimeState = {
  getItemField: () => null,
  getParam: () => null,
  getCross: () => null,
  getSheetScore: () => 0,
  getData: () => null,
}

/**
 * 先 await db，再同步挂 runtime + prepare/step。
 * 禁止在 setSqlRuntimeState 与 sync 执行之间 await，否则多引擎会串 @Item。
 */
async function withSqlRuntime<T>(
  state: SqlRuntimeState,
  run: (db: Awaited<ReturnType<typeof getSqlDb>>) => T,
): Promise<T> {
  const db = await getSqlDb()
  const prev = pushSqlRuntimeState(state)
  try {
    return run(db)
  } finally {
    restoreSqlRuntimeState(prev)
  }
}

export async function runSqlTemplate(
  sqlText: string,
  state: SqlRuntimeState,
): Promise<SelfChange[]> {
  try {
    return await withSqlRuntime(state, (db) => {
      const rewritten = rewriteTemplateSql(sqlText)
      const stmt = db.prepare(rewritten)
      try {
        const changes: SelfChange[] = []
        while (stmt.step()) {
          changes.push(...rowToChanges(stmt.getAsObject() as Record<string, unknown>))
        }
        return changes
      } finally {
        stmt.free()
      }
    })
  } catch (err) {
    logger.warn('[sql-template] execution failed:', err)
    return []
  }
}

/**
 * 选项 SQL（本地 sql.js）。
 * 第二参须为 SqlRuntimeState（含 getItemField / getParam）；可写 `@Item.xxx`、`$Param.xxx`。
 */
export async function runSqlOptions(
  sqlText: string,
  state?: SqlRuntimeState,
): Promise<SheetItemOption[]> {
  return withSqlRuntime(state ?? EMPTY_RUNTIME, (db) => {
    const stmt = db.prepare(rewriteTemplateSql(sqlText))
    try {
      const rows: Record<string, unknown>[] = []
      while (stmt.step()) {
        rows.push(stmt.getAsObject() as Record<string, unknown>)
      }
      return rows.map(rowToOption)
    } finally {
      stmt.free()
    }
  })
}

/** 结果行 → 自写变更（与 JS return { visible, required, value } 同构：列名=属性名） */
export function rowToChanges(row: Record<string, unknown>): SelfChange[] {
  const changes: SelfChange[] = []
  for (const [col, value] of Object.entries(row)) {
    const key = canonicalizeChangeKey(col)
    if (!key) {
      logger.warn('[sql] unknown result column:', col, row)
      continue
    }
    changes.push({ key, value: normalizeChangeValue(key, value) })
  }
  if (changes.length === 0) {
    logger.warn('[sql] row produced no changes:', row)
  }
  return changes
}

/**
 * 行对象 → 选项。列名只认现行驼峰：value / text / sortOrder / weightedScore /
 * isDefault / allowAdditional / parent。字典表原列须在 SQL 里 AS 别名。
 */
export function rowToOption(row: Record<string, unknown>): SheetItemOption {
  const str = (k: string): string | null => {
    const v = row[k]
    if (v === undefined || v === null || v === '') return null
    return String(v)
  }
  const num = (k: string): number | null => {
    const v = str(k)
    if (v === null) return null
    const n = Number.parseFloat(v)
    return Number.isFinite(n) ? n : null
  }
  const value = str('value') ?? ''
  const text = str('text') ?? ''
  if (!value && !text && Object.keys(row).length > 0) {
    logger.warn(
      '[sql] rowToOption: 行无 value/text；请 AS 别名（不再认 code/name）。keys=',
      Object.keys(row),
    )
  }
  return new SheetItemOption({
    value,
    text,
    sortOrder: num('sortOrder') ?? 0,
    weightedScore: num('weightedScore'),
    isDefault: toFlag(num('isDefault') === 1),
    allowAdditional: toFlag(num('allowAdditional')),
    parent: str('parent'),
  })
}
