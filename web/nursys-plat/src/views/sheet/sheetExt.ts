/**
 * 文书/文书项 extProperties 的通用解析：契约上是 JSON 字符串，缺省/脏值一律当空对象处理。
 * 单点实现，页面与表单 composable 共用，避免各写一份。
 */

/** 解析 extProperties；非对象/非法 JSON 返回空对象 */
export function parseExtJson(raw: string | null | undefined): Record<string, unknown> {
  const text = (raw ?? '').trim()
  if (!text) return {}
  try {
    const v = JSON.parse(text) as unknown
    return v && typeof v === 'object' && !Array.isArray(v) ? (v as Record<string, unknown>) : {}
  } catch {
    return {}
  }
}

/** 契约布尔：只认 1 / true。 */
export function flagOn(v: unknown): boolean {
  return v === 1 || v === true
}
