import { LAYOUT, GRID_WIDTH } from './constant'

/** 页边距：上下对称、左右对称 */
export interface PageInsets {
  top: number
  right: number
  bottom: number
  left: number
}

function clampPad(n: unknown, fallback: number): number {
  if (typeof n === 'number' && Number.isFinite(n) && n >= 0) return n
  return fallback
}

/**
 * 从根节点 props 解析页边距。
 * 只认 `paddingY`（上下）、`paddingX`（左右）；缺省用 LAYOUT.padding。
 * 不读旧版 `padding` / `paddingTop` 等字段。
 */
export function resolvePageInsets(
  props?: Record<string, unknown> | null,
): PageInsets {
  const y = clampPad(props?.paddingY, LAYOUT.padding)
  const x = clampPad(props?.paddingX, LAYOUT.padding)
  return { top: y, right: x, bottom: y, left: x }
}

/** 内容区固定宽（双轴 + 网格），不含左右边距 */
export const PAGE_CONTENT_WIDTH =
  LAYOUT.axisPulseWidth + LAYOUT.axisTempWidth + GRID_WIDTH

/** 整页逻辑宽 = 左 + 内容 + 右 */
export function pageWidthOf(insets: PageInsets): number {
  return insets.left + PAGE_CONTENT_WIDTH + insets.right
}
