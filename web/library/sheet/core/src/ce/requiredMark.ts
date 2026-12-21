/**
 * CE 必填星号（本仓库实现，非 CE 原生绘制）。
 *
 * CE 的 prefix/postfix 使用全局 `control.bracketColor` 着色；
 * preText 无独立颜色（跟正文），故必填星写在 prefix 上才能变红。
 *
 * - 填写态：必填 prefix=`*`，非必填 prefix=不可见括号
 * - 配置态：必填 prefix=`*{`，非必填 prefix=`{`
 * - 预览：不显示星号
 */
/** 与 brackets.CE_INVISIBLE_BRACKET 同值，避免循环依赖 */
const INVISIBLE = '\u2060'

export const CE_REQUIRED_MARK = '*'
/** 与 dom-gui 必填星、常见表单危险色对齐 */
export const CE_REQUIRED_BRACKET_COLOR = '#d03050'
export const CE_DESIGN_BRACE_OPEN = '{'

/** 去掉曾写在 preText 上的前导星（设计器读取版式时清洗） */
export function stripRequiredMark(preText: string | null | undefined): string {
  const s = preText ?? ''
  return s.startsWith(CE_REQUIRED_MARK) ? s.slice(CE_REQUIRED_MARK.length) : s
}

/** 填写/预览：必填用可见红星前缀，否则不可见边界符 */
export function formRequiredPrefix(required: boolean): string {
  return required ? CE_REQUIRED_MARK : INVISIBLE
}

/** 配置态：必填为 `*{`，否则 `{` */
export function designRequiredPrefix(required: boolean): string {
  return required ? `${CE_REQUIRED_MARK}${CE_DESIGN_BRACE_OPEN}` : CE_DESIGN_BRACE_OPEN
}

export function stripDesignRequiredPrefix(prefix: string | null | undefined): string {
  const s = (prefix ?? '').trim()
  if (!s || s === INVISIBLE) return CE_DESIGN_BRACE_OPEN
  if (s.startsWith(`${CE_REQUIRED_MARK}${CE_DESIGN_BRACE_OPEN}`)) return CE_DESIGN_BRACE_OPEN
  if (s === CE_REQUIRED_MARK) return CE_DESIGN_BRACE_OPEN
  const stripped = s.startsWith(CE_REQUIRED_MARK) ? s.slice(CE_REQUIRED_MARK.length) : s
  return stripped || CE_DESIGN_BRACE_OPEN
}
