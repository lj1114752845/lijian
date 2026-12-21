import { normalizeBasePanelConfig } from '../baseConfig'
import { createDefaultRichTextConfig } from './defaultConfig'
import type { RichTextPanelConfig } from './types'

export function normalizeRichTextConfig(raw: unknown): RichTextPanelConfig {
  const cfg = createDefaultRichTextConfig()
  const incoming = (raw && typeof raw === 'object' ? raw : {}) as Partial<RichTextPanelConfig>
  return {
    ...normalizeBasePanelConfig(incoming, cfg),
    html: typeof incoming.html === 'string' ? incoming.html : cfg.html,
  }
}
