import { createBasePanelConfig } from '../baseConfig'
import type { EduMediaPanelConfig } from './types'

export function createDefaultEduMediaConfig(): EduMediaPanelConfig {
  return {
    ...createBasePanelConfig({ title: '健康宣教' }),
    items: [],
    intervalSec: 8,
    fit: 'contain',
    muted: false,
  }
}
