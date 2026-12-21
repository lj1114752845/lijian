/** Number 控件：允许编辑中的半截输入（如 `-`、`36.`）。 */
export function isPartialNumberInput(raw: string): boolean {
  return raw === '' || raw === '-' || raw === '.' || raw === '-.' || /^-?\d*\.?\d*$/.test(raw)
}

/** Number 控件：非空值须为有限数字。 */
export function isCompleteNumberValue(raw: string): boolean {
  const s = raw.trim()
  if (!s || s === '-' || s === '.' || s === '-.') return false
  return /^-?(?:\d+\.?\d*|\.\d+)$/.test(s) && Number.isFinite(Number(s))
}

export function isNumberControlType(controlType: string | undefined | null): boolean {
  return String(controlType ?? '') === 'Number'
}

/**
 * CE 无原生数字控件（Number→text）：入站时去掉非法字符，保留最长合法前缀。
 * 与 dom-gui `allow-input` / mobile `isPartialNumberInput` 同口径。
 * 返回 null 表示「无需改写」（已是合法半截/完整数字输入）。
 */
export function sanitizeNumberInputForCe(raw: string): string | null {
  if (isPartialNumberInput(raw)) return null
  let s = raw
  while (s.length > 0 && !isPartialNumberInput(s)) {
    s = s.slice(0, -1)
  }
  return s
}
