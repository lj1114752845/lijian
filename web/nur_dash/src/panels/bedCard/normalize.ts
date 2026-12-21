import { normalizeBasePanelConfig } from '../baseConfig'
import { normalizeLayout } from './layout/widgets'
import { createDefaultBedCardConfig } from './defaultConfig'
import type { BedCardPanelConfig } from './types'

export function normalizeBedCardConfig(raw: unknown): BedCardPanelConfig {
  const cfg = createDefaultBedCardConfig()
  const incoming = (raw && typeof raw === 'object' ? raw : {}) as Partial<BedCardPanelConfig>
  return {
    ...normalizeBasePanelConfig(incoming, cfg),
    cardLayout: normalizeLayout(incoming.cardLayout ?? cfg.cardLayout),
    columns: typeof incoming.columns === 'number' ? incoming.columns : cfg.columns,
    cardScale:
      typeof incoming.cardScale === 'number' && incoming.cardScale > 0
        ? incoming.cardScale
        : cfg.cardScale,
    occupiedOnly: Boolean(incoming.occupiedOnly),
  }
}
