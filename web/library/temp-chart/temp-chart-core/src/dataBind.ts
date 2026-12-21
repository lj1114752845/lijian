/**
 * 非布局积木的数据来源字段绑定（相对 ITemperatureChartData）。
 * 布局容器（page / vstack / hstack / vitalSection）不暴露绑定。
 */

import type { IVitalRecord } from './types'

/** 布局容器类型：不开放数据绑定 */
export const LAYOUT_CONTAINER_TYPES = new Set([
  'page',
  'vstack',
  'hstack',
  'vitalSection',
])

export function isLayoutContainerType(type: string): boolean {
  return LAYOUT_CONTAINER_TYPES.has(type)
}

export interface ChartFieldBind {
  bind: string
  tempField: string
  pulseField: string
  heartRateField: string
}

export const DEFAULT_CHART_FIELD_BIND: ChartFieldBind = {
  bind: 'vitals',
  tempField: 'temperature',
  pulseField: 'pulse',
  heartRateField: 'heartRate',
}

export function resolveChartFieldBind(
  props?: Record<string, string | number | boolean> | null,
): ChartFieldBind {
  return {
    bind: strOr(props?.bind, DEFAULT_CHART_FIELD_BIND.bind),
    tempField: strOr(props?.tempField, DEFAULT_CHART_FIELD_BIND.tempField),
    pulseField: strOr(props?.pulseField, DEFAULT_CHART_FIELD_BIND.pulseField),
    heartRateField: strOr(
      props?.heartRateField,
      DEFAULT_CHART_FIELD_BIND.heartRateField,
    ),
  }
}

export interface BandFieldBind {
  bind: string
  slotField: string
  /** 呼吸等：特殊标记字段（如 respirationMark →「R」）；空则不读标记 */
  markField?: string
}

export function resolveRespirationBind(
  props?: Record<string, string | number | boolean> | null,
): BandFieldBind {
  const markRaw = props?.markField
  const markField =
    typeof markRaw === 'string' ? markRaw.trim() : 'respirationMark'
  return {
    bind: strOr(props?.bind, 'vitals'),
    slotField: strOr(props?.slotField, 'respiration'),
    markField,
  }
}

export function resolvePainBind(
  props?: Record<string, string | number | boolean> | null,
): BandFieldBind {
  return {
    bind: strOr(props?.bind, 'vitals'),
    slotField: strOr(props?.slotField, 'pain'),
  }
}

function strOr(
  raw: string | number | boolean | undefined,
  fallback: string,
): string {
  if (typeof raw !== 'string') return fallback
  const s = raw.trim()
  return s || fallback
}

/** 从 vitals 记录读数值字段（契约为 number；非有限数字视为缺失） */
export function readVitalSlotNumber(
  record: IVitalRecord,
  field: string,
): number | undefined {
  const key = field.trim()
  if (!key) return undefined
  const v = (record as unknown as Record<string, unknown>)[key]
  if (typeof v === 'number' && Number.isFinite(v)) return v
  return undefined
}
