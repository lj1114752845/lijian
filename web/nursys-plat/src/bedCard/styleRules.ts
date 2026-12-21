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

/** 编辑器：按 when.field/eq 取已有 set */
export function findRuleSet(
  style: BedCardWidgetStyle | undefined,
  field: string,
  eq: string,
): Partial<BedCardWidgetStyle> {
  return style?.rules?.find((r) => r.when.field === field && r.when.eq === eq)?.set ?? {}
}

/** 编辑器：合并/删除某一条声明式规则 */
export function applyRulePatch(
  style: BedCardWidgetStyle | undefined,
  field: string,
  eq: string,
  patch: Partial<BedCardWidgetStyle>,
): BedCardWidgetStyle {
  const nextStyle = { ...(style ?? {}) }
  const rules = [...(nextStyle.rules ?? [])]
  const i = rules.findIndex((r) => r.when.field === field && r.when.eq === eq)
  const prev = i >= 0 ? { ...rules[i]!.set } : {}
  const next: Partial<BedCardWidgetStyle> = { ...prev, ...patch }
  for (const key of Object.keys(patch) as (keyof BedCardWidgetStyle)[]) {
    const v = patch[key]
    if (v == null || v === '') delete next[key]
  }
  if (Object.keys(next).length === 0) {
    if (i >= 0) rules.splice(i, 1)
  } else if (i >= 0) {
    rules[i] = { when: { field, eq }, set: next }
  } else {
    rules.push({ when: { field, eq }, set: next })
  }
  nextStyle.rules = rules
  return nextStyle
}

/** 从 solid / linear-gradient 里抽上下色，供选择器编辑 */
export function parseBgStops(bg: string | undefined): { top: string | null; bottom: string | null } {
  if (!bg) return { top: null, bottom: null }
  const hexes = bg.match(/#(?:[0-9a-fA-F]{3,8})\b/g)
  if (hexes && hexes.length >= 2) return { top: hexes[0]!, bottom: hexes[1]! }
  if (hexes && hexes.length === 1) return { top: hexes[0]!, bottom: hexes[0]! }
  const t = bg.trim()
  if (/^#|^rgb/i.test(t)) return { top: t, bottom: t }
  return { top: null, bottom: null }
}

export function composeBg(top: string, bottom: string): string {
  return top === bottom ? top : `linear-gradient(180deg, ${top} 0%, ${bottom} 100%)`
}
