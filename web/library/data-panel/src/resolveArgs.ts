/**
 * dataArgs 解析（全部本地完成）：
 * - 逗号分隔配置段，空段保留（如 `7,` → ["7",""]）
 * - `@Name` 从 vars 取值（键大小写不敏感）
 * - 非 `@` 开头视为字面量
 * - toolbar `dateRange` 打包值 `YYYY-MM-DD,YYYY-MM-DD` 展开为**两个**存过入参
 *   （故 `@period,@wardCode` → [start, end, ward]）
 */

const AT_REF = /^@([A-Za-z_][A-Za-z0-9_]*)$/
const DATE_RANGE_PACKED = /^(\d{4}-\d{2}-\d{2})[,，](\d{4}-\d{2}-\d{2})$/

function varsLookup(vars: Record<string, string>): Map<string, string> {
  const m = new Map<string, string>()
  for (const [k, v] of Object.entries(vars)) {
    m.set(k.trim().toUpperCase(), v)
  }
  return m
}

/** 拆分逗号（含中文逗号），保留空段 */
export function splitDataArgs(raw: string | null | undefined): string[] {
  const s = (raw ?? '').trim()
  if (!s) return []
  return s.split(/[,，]/).map((x) => x.trim())
}

/** dateRange 打包值 → 起止两个入参；其它原样 */
export function expandArgValue(value: string): string[] {
  const m = DATE_RANGE_PACKED.exec(value.trim())
  if (m) return [m[1]!, m[2]!]
  return [value]
}

/**
 * 将 dataArgs 解析为存过字面量入参。
 * [vars] 含宿主外部参数 + toolbar 运行时值（后者覆盖同名键）。
 */
export function resolveDataArgs(
  raw: string | null | undefined,
  vars: Record<string, string> | null | undefined,
): string[] {
  const map = varsLookup(vars ?? {})
  const out: string[] = []
  for (const token of splitDataArgs(raw)) {
    const m = AT_REF.exec(token)
    let value: string
    if (!m) {
      if (token.startsWith('@')) {
        throw new Error(`未知变量引用：${token}`)
      }
      value = token
    } else {
      const key = m[1]!.toUpperCase()
      value = map.get(key) ?? ''
    }
    out.push(...expandArgValue(value))
  }
  return out
}

/** 合并外部 vars 与 toolbar 本地值（toolbar 覆盖） */
export function mergePanelVars(
  external: Record<string, string> | null | undefined,
  toolbar: Record<string, string> | null | undefined,
): Record<string, string> {
  return { ...(external ?? {}), ...(toolbar ?? {}) }
}
