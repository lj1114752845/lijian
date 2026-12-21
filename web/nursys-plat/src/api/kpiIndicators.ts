import { request } from './http'

export interface QcKpiIndicator {
  code: string
  label: string
  unit: string
  unitLabel: string
  formulaNote: string
  multiplier?: number | null
  rateScale?: number | null
  direction?: string | null
  enabled?: boolean
  sortOrder?: number | null
  calcProc?: string | null
  formulaRev?: number | null
}

export function listKpiIndicators(includeDisabled = true): Promise<QcKpiIndicator[]> {
  const q = includeDisabled ? '?includeDisabled=true' : ''
  return request<QcKpiIndicator[]>(`/qc/kpi/indicators${q}`)
}

export function upsertKpiIndicator(body: {
  code: string
  name: string
  unitCode: string
  unitLabel?: string | null
  multiplier?: number | null
  rateScale?: number
  direction?: string
  enabled?: boolean
  sortOrder?: number
  description?: string | null
  calcProc: string
}): Promise<null> {
  return request<null>('/qc/kpi/indicators', {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}

export function deleteKpiIndicator(code: string): Promise<null> {
  return request<null>(`/qc/kpi/indicators/${encodeURIComponent(code)}`, {
    method: 'DELETE',
  })
}
