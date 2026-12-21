import type { BasePanelConfig } from '../panels/baseConfig'
import type { DashSkinId } from '../skins'

export type { BasePanelConfig }

/** 护理大屏配置契约 v1 */

export type DashMode = 'edit' | 'view'

/**
 * 面板类型：开放字符串，由 panels/catalog 注册。
 * 内置：chart / table（@lijian/data-panel）；可扩展：bedCard / richText / eduMedia 等。
 */
export type DashPanelType = string

export const GRID_COLS = 120
export const GRID_ROWS = 68

/** 新面板默认格子尺寸（偏小，便于精细摆位） */
export const DEFAULT_PANEL_W = 20
export const DEFAULT_PANEL_H = 12

/** 床位卡面板默认更大一些 */
export const DEFAULT_BED_PANEL_W = 60
export const DEFAULT_BED_PANEL_H = 40

/** 富文本备忘录面板默认尺寸 */
export const DEFAULT_RICH_PANEL_W = 40
export const DEFAULT_RICH_PANEL_H = 28

/** 宣教面板默认尺寸 */
export const DEFAULT_EDU_MEDIA_PANEL_W = 48
export const DEFAULT_EDU_MEDIA_PANEL_H = 32

/** 面板最小格子尺寸 */
export const MIN_PANEL_W = 8
export const MIN_PANEL_H = 6

/** 顶栏单项文字样式 */
export interface DashHeaderTextStyle {
  fontSize: number
  color: string
}

/** 顶栏展示样式（存 localStorage） */
export interface DashHeaderStyle {
  visible: boolean
  showHospital: boolean
  showClock: boolean
  showWard: boolean
  hospital: DashHeaderTextStyle
  clock: DashHeaderTextStyle
  ward: DashHeaderTextStyle
  showLogout: boolean
}

/** 底栏：跑马条 + 页面切换 */
export interface DashFooterStyle {
  visible: boolean
  marqueeText: string
  marqueeFontSize: number
  marqueeColor: string
  marqueeSpeedSec: number
  showMarquee: boolean
  showPageSwitch: boolean
}

export interface DashCommon {
  title: string
  cols: number
  rows: number
  margin: [number, number]
  theme: DashSkinId
  activePageId: string
  header: DashHeaderStyle
  footer: DashFooterStyle
  autoScrollIntervalSec: number
  autoRefreshIntervalSec: number
}

export interface DashPanel {
  id: string
  type: DashPanelType
  x: number
  y: number
  w: number
  h: number
  /** 形状由各面板 definition.normalizeConfig 保证 */
  config: BasePanelConfig
}

export interface DashPage {
  id: string
  name: string
  panels: DashPanel[]
}

export interface DashApp {
  version: 1
  common: DashCommon
  pages: DashPage[]
}

export interface GridRect {
  x: number
  y: number
  w: number
  h: number
}
