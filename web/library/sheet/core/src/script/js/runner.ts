import { builtins } from '../../builtins'
import type { FieldValue, RecordDetails } from '../../types/record'
import { canonicalizeChangeKey, normalizeChangeValue, type SelfChange } from '../../types/selfChange'
import type { FieldAccessor, ScriptCtx } from '../../types/runtime'
import type { CrossSheetData } from '../../types/adapters'
import { logger } from '../../utils/logger'
import { preprocessJs } from './preprocess'
import { compileJsFunction } from './wrap'

/**
 * JS 脚本执行器。
 * - `__f[code]`：字段快照访问代理（`{0040}.value` / `{c}.value` 均经属性访问取快照），
 *   未知码返回空访问器（parseFloat(null||0)→0 安全）
 * - `__cross(sheet, field)`：从宿主传入的 crossSheetData 同步查找
 * - `utils = { confirm }`（无服务器交互）
 * - 返回值归一化为自写变更集（optionSource 场景返回原始结果，不做归一化）：
 *   统一契约 return { visible: 1, required: 1, value: 'x', ... }
 */

export interface JsRunnerDeps {
  getFieldValue(code: string): FieldValue
  getFieldsSnapshot(): RecordDetails
  param: Record<string, unknown>
  /** $Data 根对象（源码 → 属性袋） */
  data: Record<string, unknown>
  ctx: ScriptCtx
  utils: {
    confirm(message: string): Promise<boolean>
    api: { get(url: string): Promise<unknown>; post(url: string, data?: unknown): Promise<unknown> }
  }
  crossSheetData: CrossSheetData
}

/** __f 字段访问代理：`__f["0040"].value` 属性访问返回字段快照 */
function makeFieldProxy(deps: JsRunnerDeps): Record<string, FieldAccessor> {
  return new Proxy(
    {},
    {
      get: (_target, prop: string | symbol) => {
        if (typeof prop !== 'string') return undefined
        const v = deps.getFieldValue(prop)
        return {
          code: prop,
          value: v.value,
          text: v.text,
          additionalText: v.additionalText ?? null,
          score: v.score ?? 0,
        }
      },
    },
  )
}

function makeCrossAccessor(deps: JsRunnerDeps) {
  return (sheet: string, field: string): FieldValue | null => {
    return deps.crossSheetData[sheet]?.[field] ?? null
  }
}

export async function runJsScript(
  script: string,
  currentFieldCode: string,
  deps: JsRunnerDeps,
): Promise<unknown> {
  const { source } = preprocessJs(script, currentFieldCode)
  const factory = compileJsFunction(source)

  return factory(
    makeFieldProxy(deps),
    makeCrossAccessor(deps),
    deps.param,
    deps.data,
    builtins,
    deps.utils,
    deps.ctx,
  )
}

/** 归一化脚本返回值为自写变更集（空/异常 → 空数组 + 告警；未知 key 告警丢弃） */
export function normalizeSelfChanges(result: unknown): SelfChange[] {
  if (!result || typeof result !== 'object' || Array.isArray(result)) {
    logger.warn('[js-runner] script returned no changes:', result)
    return []
  }
  const changes: SelfChange[] = []
  for (const [key, value] of Object.entries(result)) {
    const canonical = canonicalizeChangeKey(key)
    if (!canonical) {
      logger.warn(`[js-runner] unknown change key "${key}" dropped`)
      continue
    }
    changes.push({ key: canonical, value: normalizeChangeValue(canonical, value) })
  }
  return changes
}
