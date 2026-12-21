import { request } from './http'

/** 已确认且超标：护理「指标关注」只读列表 */
export interface KpiAlert {
  valueId: number
  periodId: number
  periodType: string
  periodTypeLabel: string
  periodKey: string
  wardCode: string
  wardName: string | null
  indicatorCode: string
  indicatorName: string
  rate: number | null
  unit: string
  unitLabel: string
  targetValue: number | null
  numerator: number
  denominator: number
}

export function listMyKpiAlerts(): Promise<KpiAlert[]> {
  return request<KpiAlert[]>('/qc/kpi/alerts/mine')
}
