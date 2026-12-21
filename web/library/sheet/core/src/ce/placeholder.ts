/**
 * CE 版式模板语法：`{{ParamKey}}`。
 *
 * 契约：
 * - **只在渲染/预览/打印路径调用**。禁止进 SheetEngine、禁止参与 exportJSON，
 *   否则占位符会被当成字段值写进 details_json。
 * - 纯函数，不改入参。
 * - 未知键默认**原样保留**（正文里出现 `{{` 不能被静默吃成空）。
 * - 只替换元素的 `value` 文本，不碰 extension 等结构字段。
 */

/** 参与替换的文档区；header/footer 为 canvas-editor 原生区 */
export const CE_PLACEHOLDER_ZONES = ['header', 'main', 'footer'] as const

/** 与旧 printHeader 契约保持一致：ASCII 键名，不含中文与短键 */
const PLACEHOLDER_RE = /\{\{\s*([A-Za-z0-9_]+)\s*\}\}/g

export interface FillPlaceholdersOptions {
  /** 未命中 params 的占位符是否原样保留，默认 true */
  keepUnknown?: boolean
  /** 参与替换的区，默认 header/main/footer */
  zones?: readonly string[]
}

export function fillPlaceholders(
  doc: unknown,
  params: Record<string, unknown> | null | undefined,
  options: FillPlaceholdersOptions = {},
): unknown {
  if (doc == null) return doc
  const keepUnknown = options.keepUnknown !== false
  const zones = options.zones ?? CE_PLACEHOLDER_ZONES
  const values = params ?? {}
  const replacer = (source: string): string =>
    source.replace(PLACEHOLDER_RE, (raw, key: string) => {
      if (!Object.prototype.hasOwnProperty.call(values, key)) {
        return keepUnknown ? raw : ''
      }
      const v = values[key]
      // 已知键但无值：留空，与旧页眉行为一致
      if (v == null) return ''
      return String(v).trim()
    })

  const cloned = cloneJson(doc)
  // 旧形态：文档本身就是元素数组
  if (Array.isArray(cloned)) {
    replaceInList(cloned, replacer)
    return cloned
  }
  if (typeof cloned !== 'object') return cloned
  const out = cloned as Record<string, unknown>
  for (const zone of zones) {
    const list = out[zone]
    if (Array.isArray(list)) replaceInList(list, replacer)
  }
  return out
}

/** 文档里是否还有未展开的占位符（供宿主决定是否跳过预览重算） */
export function hasPlaceholders(doc: unknown): boolean {
  if (doc == null) return false
  let found = false
  walk(doc, (value) => {
    if (found) return
    PLACEHOLDER_RE.lastIndex = 0
    if (PLACEHOLDER_RE.test(value)) found = true
  })
  return found
}

function replaceInList(list: unknown[], replacer: (s: string) => string): void {
  for (const item of list) walk(item, (value, owner) => {
    owner.value = replacer(value)
  })
}

function walk(node: unknown, visit: (value: string, owner: Record<string, unknown>) => void): void {
  if (node == null) return
  if (Array.isArray(node)) {
    for (const item of node) walk(item, visit)
    return
  }
  if (typeof node !== 'object') return
  const o = node as Record<string, unknown>
  if (typeof o.value === 'string' && o.value.includes('{{')) {
    visit(o.value, o)
  }
  for (const v of Object.values(o)) {
    if (v && typeof v === 'object') walk(v, visit)
  }
}

function cloneJson<T>(v: T): T {
  return JSON.parse(JSON.stringify(v)) as T
}
