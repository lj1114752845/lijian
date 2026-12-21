import type { BedCardRow, BedCardStyleRule, BedCardWidgetStyle } from '../types/bedCardLayout'
import { rowValue } from './row'

function ruleMatches(rule: BedCardStyleRule, row: BedCardRow): boolean {
  const { field, eq, neq, nonempty } = rule.when
  const value = rowValue(row, field)
  if (nonempty === true && !value) return false
  if (nonempty === true && value && eq === undefined && neq === undefined) return true
  if (eq !== undefined && value !== eq) return false
  if (neq !== undefined && value === neq) return false
  if (eq === undefined && neq === undefined && nonempty !== true) return false
  return true
}

/** 合并基础样式 + 命中的声明式规则（后者覆盖前者） */
export function resolveStyle(
  base: BedCardWidgetStyle | undefined,
  row: BedCardRow,
): Omit<BedCardWidgetStyle, 'rules'> {
  const { rules = [], ...rest } = base ?? {}
  const out: Omit<BedCardWidgetStyle, 'rules'> = { ...rest }
  for (const rule of rules) {
    if (!ruleMatches(rule, row)) continue
    Object.assign(out, rule.set)
  }
  return out
}

export function styleToCss(style: Omit<BedCardWidgetStyle, 'rules'>): Record<string, string> {
  const css: Record<string, string> = {}
  if (style.fontSize != null) css.fontSize = `${style.fontSize}px`
  if (style.fontWeight != null) css.fontWeight = String(style.fontWeight)
  if (style.color) css.color = style.color
  if (style.background) css.background = style.background
  if (style.borderRadius != null) css.borderRadius = `${style.borderRadius}px`
  if (style.textAlign) css.textAlign = style.textAlign
  if (style.paddingX != null || style.paddingY != null) {
    const py = style.paddingY ?? 0
    const px = style.paddingX ?? 0
    css.padding = `${py}px ${px}px`
  }
  if (style.lineHeight != null) css.lineHeight = String(style.lineHeight)
  if (style.lineClamp != null && style.lineClamp > 0) {
    css.display = '-webkit-box'
    css.overflow = 'hidden'
    ;(css as Record<string, string>).webkitLineClamp = String(style.lineClamp)
    ;(css as Record<string, string>).WebkitBoxOrient = 'vertical'
  }
  return css
}
