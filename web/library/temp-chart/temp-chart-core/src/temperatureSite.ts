import type { TemperatureSite } from './types'

const SITE_LABEL: Record<TemperatureSite, string> = {
  oral: '口温',
  axilla: '腋温',
  rectum: '肛温',
}

/**
 * 途径码归一：护理 axillary/rectal → 引擎 axilla/rectum；未知回落 oral。
 */
export function normalizeTemperatureSite(raw: unknown): TemperatureSite {
  const s = String(raw ?? '')
    .trim()
    .toLowerCase()
  if (s === 'oral' || s === 'mouth') return 'oral'
  if (s === 'axilla' || s === 'axillary') return 'axilla'
  if (s === 'rectum' || s === 'rectal') return 'rectum'
  return 'oral'
}

export function temperatureSiteLabel(raw: unknown): string {
  return SITE_LABEL[normalizeTemperatureSite(raw)]
}
