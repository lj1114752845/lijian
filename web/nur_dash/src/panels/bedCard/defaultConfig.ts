import { createBasePanelConfig } from '../baseConfig'
import { cloneLayout } from './layout/widgets'
import { defaultBedCardLayout } from './layout/defaultLayout'
import type { BedCardPanelConfig } from './types'

export function createDefaultBedCardConfig(): BedCardPanelConfig {
  return {
    ...createBasePanelConfig({
      title: '床位卡',
      dataSource: 'usp_bed_board_list',
      dataArgs: '@WardCode',
    }),
    cardLayout: cloneLayout(defaultBedCardLayout),
    columns: 0,
    cardScale: 1,
    occupiedOnly: false,
  }
}
