import { COLORS } from './constant'

/** chart 积木曲线配色（默认对齐知识库：体温蓝、脉搏/心率红） */
export interface ChartPaintColors {
  tempColor: string
  pulseColor: string
  heartRateColor: string
  /** 物理降温符号/虚线，默认红 */
  coolingColor: string
}

export const DEFAULT_CHART_COLORS: ChartPaintColors = {
  tempColor: COLORS.blue,
  pulseColor: COLORS.red,
  heartRateColor: COLORS.red,
  coolingColor: COLORS.red,
}

function hexOr(
  raw: string | number | boolean | undefined,
  fallback: string,
): string {
  if (typeof raw !== 'string') return fallback
  const s = raw.trim()
  if (/^#[0-9a-fA-F]{6}$/.test(s)) return s
  if (/^#[0-9a-fA-F]{8}$/.test(s)) return s.slice(0, 7)
  return fallback
}

export function resolveChartPaintColors(
  props?: Record<string, string | number | boolean> | null,
): ChartPaintColors {
  return {
    tempColor: hexOr(props?.tempColor, DEFAULT_CHART_COLORS.tempColor),
    pulseColor: hexOr(props?.pulseColor, DEFAULT_CHART_COLORS.pulseColor),
    heartRateColor: hexOr(
      props?.heartRateColor,
      DEFAULT_CHART_COLORS.heartRateColor,
    ),
    coolingColor: hexOr(props?.coolingColor, DEFAULT_CHART_COLORS.coolingColor),
  }
}
