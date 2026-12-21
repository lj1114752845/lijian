import { normalizeBasePanelConfig } from '../baseConfig'
import { createDefaultEduMediaConfig } from './defaultConfig'
import type { EduMediaFit, EduMediaItem, EduMediaPanelConfig } from './types'

function normalizeEduMediaItem(raw: unknown): EduMediaItem | null {
  if (!raw || typeof raw !== 'object') return null
  const o = raw as Partial<EduMediaItem>
  const resourceId = typeof o.resourceId === 'string' ? o.resourceId.trim() : ''
  const url = typeof o.url === 'string' ? o.url.trim() : ''
  if (!resourceId || !url) return null
  return {
    resourceId,
    url,
    contentType: typeof o.contentType === 'string' ? o.contentType : 'application/octet-stream',
    fileName: typeof o.fileName === 'string' ? o.fileName : resourceId,
  }
}

export function normalizeEduMediaConfig(raw: unknown): EduMediaPanelConfig {
  const cfg = createDefaultEduMediaConfig()
  const incoming = (raw && typeof raw === 'object' ? raw : {}) as Partial<EduMediaPanelConfig>
  const items = Array.isArray(incoming.items)
    ? incoming.items.map(normalizeEduMediaItem).filter((x): x is EduMediaItem => !!x)
    : cfg.items
  const interval =
    typeof incoming.intervalSec === 'number' && Number.isFinite(incoming.intervalSec)
      ? Math.max(2, Math.min(3600, Math.round(incoming.intervalSec)))
      : cfg.intervalSec
  const fit: EduMediaFit = incoming.fit === 'cover' ? 'cover' : 'contain'
  return {
    ...normalizeBasePanelConfig(incoming, cfg),
    items,
    intervalSec: interval,
    fit,
    muted: incoming.muted === true,
  }
}
