import { request } from './http'

export type QcKpiPeriodType = 'WEEK' | 'MONTH' | 'QUARTER' | 'YEAR'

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

export interface QcKpiValue {
  id: number
  periodId: number
  indicatorCode: string
  indicatorName: string
  numerator: number
  denominator: number
  rate: number | null
  unit: string
  unitLabel: string
  source: string
  sourceLabel: string
  autoNumerator: number | null
  autoDenominator: number | null
  targetValue: number | null
  alert: boolean
  calcStatus?: string
  errorMessage?: string | null
  note: string | null
}

export interface QcKpiPeriod {
  id: number
  periodType: QcKpiPeriodType | string
  periodTypeLabel: string
  periodKey: string
  rangeFrom: string
  rangeTo: string
  wardCode: string
  wardName: string | null
  status: string
  statusLabel: string
  indicatorCodes: string[]
  remark: string | null
  confirmedAt: string | null
  confirmedBy: string | null
  confirmedName: string | null
  createTime: string | null
  alertCount: number
  valueCount?: number
  values: QcKpiValue[]
}

export interface QcKpiTarget {
  id: number
  indicatorCode: string
  indicatorName: string | null
  wardCode: string | null
  targetValue: number
  enabled: boolean
  remark: string | null
}

export function listKpiIndicators(includeDisabled = false): Promise<QcKpiIndicator[]> {
  const q = includeDisabled ? '?includeDisabled=true' : ''
  return request<QcKpiIndicator[]>(`/qc/kpi/indicators${q}`)
}

export function listKpiPeriods(opts?: {
  periodType?: string | null
  periodKey?: string | null
}): Promise<QcKpiPeriod[]> {
  const q = new URLSearchParams()
  const type = opts?.periodType?.trim()
  const key = opts?.periodKey?.trim()
  if (type) q.set('periodType', type)
  if (key) q.set('periodKey', key)
  const qs = q.toString()
  return request<QcKpiPeriod[]>(`/qc/kpi/periods${qs ? `?${qs}` : ''}`)
}

export function ensureKpiPeriod(body: {
  periodType: QcKpiPeriodType | string
  periodKey: string
  wardCode: string
  indicatorCodes?: string[]
}): Promise<number> {
  return request<number>('/qc/kpi/periods', {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function getKpiPeriod(id: number): Promise<QcKpiPeriod> {
  return request<QcKpiPeriod>(`/qc/kpi/periods/${id}`)
}

export function recalcKpiPeriod(id: number): Promise<null> {
  return request<null>(`/qc/kpi/periods/${id}/recalc`, { method: 'POST' })
}

export function adjustKpiValue(
  periodId: number,
  indicatorCode: string,
  body: { numerator?: number | null; denominator?: number | null; note?: string | null },
): Promise<null> {
  return request<null>(`/qc/kpi/periods/${periodId}/values/${encodeURIComponent(indicatorCode)}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}

export function confirmKpiPeriod(id: number): Promise<null> {
  return request<null>(`/qc/kpi/periods/${id}/confirm`, { method: 'POST' })
}

export function reopenKpiPeriod(id: number): Promise<null> {
  return request<null>(`/qc/kpi/periods/${id}/reopen`, { method: 'POST' })
}

export function listKpiTargets(): Promise<QcKpiTarget[]> {
  return request<QcKpiTarget[]>('/qc/kpi/targets')
}

export function upsertKpiTarget(body: {
  indicatorCode: string
  wardCode?: string | null
  targetValue: number
  remark?: string | null
}): Promise<null> {
  return request<null>('/qc/kpi/targets', {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}
