import { SheetItemOption } from '../entities/meta/SheetItemOption'
import {
  DATA_TRIGGER,
  normalizeTriggerToken,
  PARAM_TRIGGER,
  SCORE_TRIGGER,
  SHEET_TRIGGER,
} from '../engine/triggerTokens'
import type { CrossSheetData } from '../types/adapters'
import type { ControlType } from '../types/config'
import type { FieldValue, RecordDetails } from '../types/record'
import type { ScriptContextInfo, ScriptDialect, ScriptKind } from '../types/runtime'
import type { SelfChange } from '../types/selfChange'

/** 与 ScriptRunner 返回同构（避免与 script/index 循环依赖） */
export interface CachedScriptRunResult {
  changes: SelfChange[]
  rawResult: unknown
}

/**
 * 表格多行 init / 批量 addRows 窗口内的脚本结果缓存。
 * 默认关闭；SheetForm 单引擎不受影响。
 *
 * 窗口：`const t = beginScriptCacheSession()` → 多行 createData/importJSON → `endScriptCacheSession(t)`。
 * 多表并存时必须用返回的 token 配对 end；禁止无 token 的「全局 end」踢掉别人的窗口。
 */

export interface ScriptCacheKeyInput {
  kind: ScriptKind
  dialect: ScriptDialect
  script: string
  itemCode: string
  controlType: ControlType
  param: Record<string, unknown>
  fields: RecordDetails
  dataBag: Record<string, unknown>
  crossSheetData: CrossSheetData
  context: ScriptContextInfo
  /** triggerFields 解析后的依赖；有则只纳入相关字段/param/data，缩小 key */
  dependencyTokens?: string[]
}

/** begin 返回的会话句柄；end 必须带同一句柄 */
export type ScriptCacheSessionToken = number

let active = false
let nextToken = 1
const openSessions = new Set<ScriptCacheSessionToken>()
const store = new Map<string, CachedScriptRunResult>()

export function beginScriptCacheSession(): ScriptCacheSessionToken {
  const token = nextToken++
  if (openSessions.size === 0) store.clear()
  openSessions.add(token)
  active = true
  return token
}

/**
 * 结束指定会话。须传 begin 得到的 token（见 withScriptCache）；勿盲调。
 */
export function endScriptCacheSession(token: ScriptCacheSessionToken): void {
  openSessions.delete(token)
  if (openSessions.size === 0) {
    active = false
    store.clear()
  }
}

export function isScriptCacheSessionActive(): boolean {
  return active
}

/** 稳定序列化：键排序，避免同内容不同 key 顺序导致 miss */
function stableStringify(value: unknown): string {
  return JSON.stringify(value, (_k, v) => {
    if (v && typeof v === 'object' && !Array.isArray(v)) {
      const obj = v as Record<string, unknown>
      const sorted: Record<string, unknown> = {}
      for (const key of Object.keys(obj).sort()) {
        sorted[key] = obj[key]
      }
      return sorted
    }
    return v
  })
}

function fieldSnap(fields: RecordDetails, codes?: Set<string>): Record<string, unknown> {
  const out: Record<string, unknown> = {}
  const keys = codes ? [...codes].sort() : Object.keys(fields).sort()
  for (const code of keys) {
    const f: FieldValue = fields[code]
    out[code] = {
      value: f?.value ?? null,
      text: f?.text ?? null,
      additionalText: f?.additionalText ?? null,
      score: f?.score ?? 0,
    }
  }
  return out
}

function pickParam(param: Record<string, unknown>, keys: Set<string> | 'all'): Record<string, unknown> {
  if (keys === 'all') return param
  const out: Record<string, unknown> = {}
  for (const k of [...keys].sort()) {
    if (k in param) out[k] = param[k]
  }
  return out
}

function pickDataBag(
  bag: Record<string, unknown>,
  mode: 'all' | { sources: Set<string>; paths: string[] },
): Record<string, unknown> {
  if (mode === 'all') return bag
  const out: Record<string, unknown> = {}
  for (const src of mode.sources) {
    if (src in bag) out[src] = bag[src]
  }
  // 路径级：保留涉及的源码整袋（属性级过滤收益有限且易漏）
  for (const path of mode.paths) {
    const parts = path.split('.')
    const src = parts[1]
    if (src && src in bag && !(src in out)) out[src] = bag[src]
  }
  return out
}

function slimByDependencyTokens(input: ScriptCacheKeyInput): {
  param: Record<string, unknown>
  fields: Record<string, unknown>
  dataBag: Record<string, unknown>
  crossSheetData: CrossSheetData
  includeScore: boolean
} {
  const raw = input.dependencyTokens ?? []
  const tokens = raw
    .map((t) => normalizeTriggerToken(t))
    .filter((t): t is string => Boolean(t))

  if (tokens.length === 0) {
    return {
      param: input.param,
      fields: fieldSnap(input.fields),
      dataBag: input.dataBag,
      crossSheetData: input.crossSheetData,
      includeScore: true,
    }
  }

  const fieldCodes = new Set<string>()
  let paramMode: Set<string> | 'all' = new Set()
  let dataMode: 'all' | { sources: Set<string>; paths: string[] } = {
    sources: new Set(),
    paths: [],
  }
  let includeScore = false
  let needCross = false

  for (const t of tokens) {
    if (t === SCORE_TRIGGER) {
      includeScore = true
      continue
    }
    if (t === SHEET_TRIGGER) continue
    if (t === PARAM_TRIGGER) {
      paramMode = 'all'
      continue
    }
    if (t.startsWith(`${PARAM_TRIGGER}.`)) {
      if (paramMode !== 'all') paramMode.add(t.slice(PARAM_TRIGGER.length + 1))
      continue
    }
    if (t === DATA_TRIGGER) {
      dataMode = 'all'
      continue
    }
    if (t.startsWith(`${DATA_TRIGGER}.`)) {
      if (dataMode !== 'all') {
        dataMode.paths.push(t)
        const src = t.split('.')[1]
        if (src) dataMode.sources.add(src)
      }
      continue
    }
    // 普通字段码；含跨表引用时仍可能读 cross，保守纳入
    fieldCodes.add(t)
    if (t.includes('.')) needCross = true
  }

  return {
    param: pickParam(input.param, paramMode),
    fields: fieldSnap(input.fields, fieldCodes),
    dataBag: pickDataBag(input.dataBag, dataMode),
    crossSheetData: needCross ? input.crossSheetData : {},
    includeScore,
  }
}

export function buildScriptCacheKey(input: ScriptCacheKeyInput): string {
  const slim = slimByDependencyTokens(input)
  return stableStringify({
    kind: input.kind,
    dialect: input.dialect,
    script: input.script,
    itemCode: input.itemCode,
    controlType: input.controlType,
    param: slim.param,
    fields: slim.fields,
    dataBag: slim.dataBag,
    crossSheetData: slim.crossSheetData,
    context: {
      sheetCode: input.context.sheetCode,
      patientId: input.context.patientId,
      visitId: input.context.visitId,
      status: input.context.status,
      score: slim.includeScore ? input.context.score : undefined,
      // recordId / recordTime 刻意不入 key：多行新建常不同，纳入会打满缓存。
      // 约定：依赖 recordId/recordTime 的脚本不要放在多行 init / withScriptCache 路径。
    },
  })
}

function cloneRawResult(raw: unknown): unknown {
  if (raw == null) return raw
  if (Array.isArray(raw)) {
    return raw.map((item) => {
      if (item instanceof SheetItemOption) {
        return new SheetItemOption(item.toJSON())
      }
      if (item && typeof item === 'object' && 'value' in item && 'text' in item) {
        return { ...(item as Record<string, unknown>) }
      }
      return item
    })
  }
  if (typeof raw === 'object') {
    try {
      return JSON.parse(JSON.stringify(raw))
    } catch {
      return raw
    }
  }
  return raw
}

export function cloneScriptRunResult(result: CachedScriptRunResult): CachedScriptRunResult {
  return {
    changes: result.changes.map((c) => ({ ...c })),
    rawResult: cloneRawResult(result.rawResult),
  }
}

export function getScriptCache(key: string): CachedScriptRunResult | undefined {
  if (!active) return undefined
  const hit = store.get(key)
  return hit ? cloneScriptRunResult(hit) : undefined
}

export function setScriptCache(key: string, result: CachedScriptRunResult): void {
  if (!active) return
  store.set(key, cloneScriptRunResult(result))
}

/** 测试用 */
export function scriptCacheSizeForTest(): number {
  return store.size
}
