import { request } from './http'

export type VitalSignKind = 'CHART' | 'EXTRA'

export interface VitalSignItemConfig {
  code: string
  name: string
  kind: VitalSignKind | string
  unit?: string | null
  valueMin?: number | null
  valueMax?: number | null
  sortOrder: number
  enabled: number
}

export interface SaveVitalSignItemPayload {
  code: string
  name: string
  kind: string
  unit?: string | null
  valueMin?: number | null
  valueMax?: number | null
  sortOrder?: number
  enabled?: number
}

export function listVitalSignItemConfigs(): Promise<VitalSignItemConfig[]> {
  return request('/vital-sign-items')
}

export function saveVitalSignItemConfigs(items: SaveVitalSignItemPayload[]): Promise<VitalSignItemConfig[]> {
  return request('/vital-sign-items', {
    method: 'PUT',
    body: JSON.stringify({ items }),
  })
}
