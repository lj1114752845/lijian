/**
 * 表单级 $Data 缓存：第二层为源码 → 属性对象。
 * - 普通 DataSource：`$Data.源.属性`（三层）
 * - TableSheet 列袋：`$Data.表项.列码.value|text|score`（四层）；
 *   三层 `$Data.表项.列码` 读时等同 `.value`
 * 触发：`$DATA`、`$DATA.源.属性`、`$DATA.表.列.属性`（无 `$DATA.源` 中间档）
 */

export type DataSourceBag = Record<string, unknown>

/** TableSheet 列投影袋 */
export type TableSheetColumnAttrBag = {
  value: unknown[]
  text: unknown[]
  score: unknown[]
}

export type TableSheetColumnAttr = keyof TableSheetColumnAttrBag

/** 一次写入产生的触发 token（已规范为 $DATA…） */
export interface DataBagDiff {
  /** 是否有任何变化（含整源清空） */
  changed: boolean
  /** 要 propagate 的触发字：$DATA、$DATA.code.prop[。.attr] */
  tokens: string[]
}

function isPlainObject(v: unknown): v is Record<string, unknown> {
  return v !== null && typeof v === 'object' && !Array.isArray(v)
}

/** 是否为 TableSheet 列三属性袋 */
export function isTableSheetColumnBag(v: unknown): v is TableSheetColumnAttrBag {
  return (
    isPlainObject(v) &&
    Array.isArray(v.value) &&
    Array.isArray(v.text) &&
    Array.isArray(v.score)
  )
}

export function mapTableSheetColumnAttr(raw: string): TableSheetColumnAttr {
  const a = raw.trim().toLowerCase()
  if (a === 'text') return 'text'
  if (a === 'score') return 'score'
  return 'value'
}

function valuesEqual(a: unknown, b: unknown): boolean {
  if (Object.is(a, b)) return true
  if (Array.isArray(a) && Array.isArray(b)) {
    if (a.length !== b.length) return false
    for (let i = 0; i < a.length; i++) {
      if (!valuesEqual(a[i], b[i])) return false
    }
    return true
  }
  if (isTableSheetColumnBag(a) && isTableSheetColumnBag(b)) {
    return (
      valuesEqual(a.value, b.value) &&
      valuesEqual(a.text, b.text) &&
      valuesEqual(a.score, b.score)
    )
  }
  return false
}

/** 规范化 DataSource 脚本结果为属性袋；数组 / 非对象 → null（清空） */
export function normalizeDataSourcePayload(raw: unknown): DataSourceBag | null {
  if (raw === undefined || raw === null) return null
  if (Array.isArray(raw)) {
    return null
  }
  if (!isPlainObject(raw)) return null
  // 若误用 SelfChange 形态 { value: {...} }，解一层
  if (
    isPlainObject(raw.value) &&
    !Array.isArray(raw.value) &&
    Object.keys(raw).every((k) =>
      ['value', 'text', 'additionalText', 'score', 'message', 'validate'].includes(k),
    )
  ) {
    return { ...(raw.value as DataSourceBag) }
  }
  return { ...raw }
}

function pushColumnTokens(
  tokens: string[],
  sourceCode: string,
  colCode: string,
  prevVal: unknown,
  nextVal: unknown,
): boolean {
  const empty: TableSheetColumnAttrBag = { value: [], text: [], score: [] }
  const prev = isTableSheetColumnBag(prevVal) ? prevVal : empty
  const next = isTableSheetColumnBag(nextVal) ? nextVal : empty
  let any = false
  for (const attr of ['value', 'text', 'score'] as const) {
    if (!valuesEqual(prev[attr], next[attr])) {
      tokens.push(`$DATA.${sourceCode}.${colCode}.${attr}`)
      any = true
    }
  }
  if (any) {
    // 三层触发：依赖 `$DATA.表.列` 的脚本（等同跟 value）也能跑
    tokens.push(`$DATA.${sourceCode}.${colCode}`)
  }
  return any
}

/**
 * 将 next 整包写入 bag[sourceCode]，按 key diff 生成触发 token。
 * next === null：删除整源，旧有 key 均发属性级删除触发。
 */
export function applyDataSourceWrite(
  bag: Record<string, DataSourceBag | null | undefined>,
  sourceCode: string,
  next: DataSourceBag | null,
): DataBagDiff {
  const code = sourceCode.trim()
  if (!code) return { changed: false, tokens: [] }

  const prev = bag[code]
  const prevObj: DataSourceBag = isPlainObject(prev) ? prev : {}
  const nextObj: DataSourceBag | null = next
  const tokens: string[] = []
  let changed = false

  if (nextObj === null) {
    if (prev === undefined || prev === null) {
      bag[code] = null
      return { changed: false, tokens: [] }
    }
    for (const k of Object.keys(prevObj)) {
      const pv = prevObj[k]
      if (isTableSheetColumnBag(pv)) {
        pushColumnTokens(tokens, code, k, pv, null)
      } else {
        tokens.push(`$DATA.${code}.${k}`)
      }
    }
    bag[code] = null
    changed = true
  } else {
    const prevKeys = new Set(Object.keys(prevObj))
    const nextKeys = new Set(Object.keys(nextObj))
    for (const k of nextKeys) {
      const pv = prevObj[k]
      const nv = nextObj[k]
      if (isTableSheetColumnBag(pv) || isTableSheetColumnBag(nv)) {
        if (pushColumnTokens(tokens, code, k, pv, nv)) changed = true
      } else if (!prevKeys.has(k) || !valuesEqual(pv, nv)) {
        tokens.push(`$DATA.${code}.${k}`)
        changed = true
      }
    }
    for (const k of prevKeys) {
      if (nextKeys.has(k)) continue
      const pv = prevObj[k]
      if (isTableSheetColumnBag(pv)) {
        if (pushColumnTokens(tokens, code, k, pv, null)) changed = true
      } else {
        tokens.push(`$DATA.${code}.${k}`)
        changed = true
      }
    }
    bag[code] = nextObj
  }

  if (!changed) return { changed: false, tokens: [] }

  tokens.push('$DATA')
  const seen = new Set<string>()
  const uniq: string[] = []
  for (const t of tokens) {
    if (seen.has(t)) continue
    seen.add(t)
    uniq.push(t)
  }
  return { changed: true, tokens: uniq }
}

/**
 * 读 $Data 路径。
 * - prop 空：整源
 * - 仅 prop：普通属性，或 TableSheet 列袋时返回 `.value`（三层简写）
 * - prop + attr：列袋的 value|text|score
 */
export function resolveDataProp(
  bag: Record<string, DataSourceBag | null | undefined>,
  sourceCode: string,
  prop?: string | null,
  attr?: string | null,
): unknown {
  const src = bag[sourceCode.trim()]
  if (src === undefined || src === null) return null
  if (prop === undefined || prop === null || prop === '') return src
  if (!Object.prototype.hasOwnProperty.call(src, prop)) return null
  const cell = src[prop]
  const rawAttr = attr?.trim()
  if (!rawAttr) {
    if (isTableSheetColumnBag(cell)) return cell.value
    return cell
  }
  if (!isTableSheetColumnBag(cell)) return null
  return cell[mapTableSheetColumnAttr(rawAttr)]
}

/** 脚本只读快照：深拷贝，改副本不影响引擎袋（目标环境可能无 structuredClone） */
export function cloneDataBagForScript(
  bag: Record<string, DataSourceBag | null | undefined>,
): Record<string, DataSourceBag | null | undefined> {
  const out: Record<string, DataSourceBag | null | undefined> = {}
  for (const [k, v] of Object.entries(bag)) {
    if (v == null) continue
    try {
      out[k] = JSON.parse(JSON.stringify(v)) as DataSourceBag
    } catch {
      out[k] = { ...v }
    }
  }
  return out
}
