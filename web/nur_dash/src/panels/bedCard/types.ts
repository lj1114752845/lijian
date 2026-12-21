import type { BasePanelConfig } from '../baseConfig'
import type { BedCardLayout } from './layout/types'

export interface BedCardPanelConfig extends BasePanelConfig {
  /** 单卡布局（与护理端 schema 对齐，存本面板配置） */
  cardLayout: BedCardLayout
  /** 网格列数；0 = 按卡片宽度自适应 */
  columns: number
  /** 看板内卡片缩放（1 = 布局原始尺寸） */
  cardScale: number
  /** 仅显示在床（有人） */
  occupiedOnly: boolean
}
