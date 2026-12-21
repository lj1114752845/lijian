/**
 * 宿主传入的语义色 token；文书内部再映射到 label / unit / error 等。
 * 值可为实色（#fff）或 CSS 变量名（var(--color-text)）。
 */
export interface SheetTableTheme {
  /** 主文字（分组标题等） */
  text?: string
  /** 次要文字（字段标签） */
  textSecondary?: string
  /** 弱化文字（单位） */
  textMuted?: string
  /** 危险色（必填星号、校验错误） */
  danger?: string
  /** 表单画布底；缺省透明 */
  surface?: string
  /** 分组卡 / 分页面板填充 */
  card?: string
  /** 边框 */
  border?: string
}

/** 根节点 CSS 变量名 */
export const SHEET_THEME_VARS = {
  text: '--sheet-text',
  textSecondary: '--sheet-text-secondary',
  textMuted: '--sheet-text-muted',
  danger: '--sheet-danger',
  surface: '--sheet-surface',
  card: '--sheet-card',
  border: '--sheet-border',
} as const

/** 把 theme 转成可绑到根节点的 style 对象（仅含已传字段） */
export function sheetThemeStyle(
  theme: SheetTableTheme | null | undefined,
): Record<string, string> | undefined {
  if (!theme) return undefined
  const style: Record<string, string> = {}
  if (theme.text) style[SHEET_THEME_VARS.text] = theme.text
  if (theme.textSecondary) style[SHEET_THEME_VARS.textSecondary] = theme.textSecondary
  if (theme.textMuted) style[SHEET_THEME_VARS.textMuted] = theme.textMuted
  if (theme.danger) style[SHEET_THEME_VARS.danger] = theme.danger
  if (theme.surface) style[SHEET_THEME_VARS.surface] = theme.surface
  if (theme.card) style[SHEET_THEME_VARS.card] = theme.card
  if (theme.border) style[SHEET_THEME_VARS.border] = theme.border
  return Object.keys(style).length ? style : undefined
}
