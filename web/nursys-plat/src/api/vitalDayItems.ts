import { request } from './http'

export type VitalDayWidget = 'NUMBER' | 'TEXT' | 'SUGGEST'
export type VitalDaySource = 'HAND' | 'IO_SHEET' | 'ALLERGY'
export type VitalDaySpan = 'HALF' | 'FULL'

export interface VitalDayItemConfig {
  code: string
  name: string
  source: VitalDaySource | string
  unit?: string | null
  sortOrder: number
  widget: VitalDayWidget | string
  span: VitalDaySpan | string
  enabled: number
  suggestOptions?: string[] | null
  chartKey?: string | null
  mapping?: string | null
  valueMin?: number | null
  valueMax?: number | null
}

export interface SaveVitalDayItemPayload {
  code: string
  name: string
  widget: string
  source: string
  unit?: string | null
  span?: string
  sortOrder?: number
  enabled?: number
  suggestOptions?: string[] | null
  chartKey?: string | null
  mapping?: string | null
  valueMin?: number | null
  valueMax?: number | null
}

export function listVitalDayItemConfigs(): Promise<VitalDayItemConfig[]> {
  return request('/vital-day-items')
}

export function saveVitalDayItemConfigs(items: SaveVitalDayItemPayload[]): Promise<VitalDayItemConfig[]> {
  return request('/vital-day-items', {
    method: 'PUT',
    body: JSON.stringify({ items }),
  })
}
