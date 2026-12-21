/**
 * 文书/表格设计器抽屉宽度：跟随纸面宽度并设最小宽，避免小屏被挤压。
 * 纯函数 + 常量，与页面状态无关。
 */
import { RECORD_CE_LANDSCAPE_WIDTH } from '../../sheet/recordCePreview'

export type CeLayoutKind = 'form' | 'table'

/** A4 纵向纸面宽度（px，96dpi） */
export const CE_PAPER_PORTRAIT_W = 794
export const DRAWER_PAD = 56
export const DRAWER_MIN_PREVIEW = 480
export const DRAWER_MIN_DESIGNER = 880
/** 设计器左右栏各占宽度 */
export const DESIGNER_SIDE_W = 300

export function clampDrawerWidth(desired: number, minW: number): number {
  const maxW = typeof window !== 'undefined' ? Math.max(minW, window.innerWidth - 24) : desired
  return Math.min(maxW, Math.max(minW, Math.round(desired)))
}

export function previewDrawerWidthFor(kind: CeLayoutKind): number {
  const paper = kind === 'table' ? RECORD_CE_LANDSCAPE_WIDTH : CE_PAPER_PORTRAIT_W
  return clampDrawerWidth(paper + DRAWER_PAD, DRAWER_MIN_PREVIEW)
}

export function formDesignerDrawerWidth(): number {
  return clampDrawerWidth(CE_PAPER_PORTRAIT_W + DESIGNER_SIDE_W * 2 + DRAWER_PAD, DRAWER_MIN_DESIGNER)
}

/** 表格版式暂无左右栏，宽随横版纸面 */
export function tableDesignerDrawerWidth(): number {
  return clampDrawerWidth(RECORD_CE_LANDSCAPE_WIDTH + DRAWER_PAD, DRAWER_MIN_DESIGNER)
}
