/** 元数据 reserved1 为空或非法时的床卡风险标背景色 */
export const RISK_TAG_FALLBACK_BG = '#e74c3c'

/** 合法色值返回规范化字符串，否则 null */
export function normalizeCssColor(raw: string | null | undefined): string | null {
  const v = raw?.trim()
  if (!v) return null
  if (/^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$/.test(v)) return v
  return null
}
