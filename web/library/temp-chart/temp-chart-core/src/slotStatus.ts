/**
 * 时点状态：拒测 / 不升 / 外出等（画在体温脉搏曲线区）。
 * 有状态时不画该档数值点；是否断连由 chart.breakOnStatus 控制（默认 true）。
 */

import { COLORS } from './constant'

export const VitalSlotStatus = {
  None: 'none',
  Refused: 'refused',
  NotRising: 'not_rising',
  Unmeasurable: 'unmeasurable',
  Out: 'out',
  Leave: 'leave',
} as const

export type VitalSlotStatus =
  (typeof VitalSlotStatus)[keyof typeof VitalSlotStatus]

export function parseVitalSlotStatus(raw: unknown): VitalSlotStatus {
  const s = String(raw ?? '').trim()
  if (
    s === VitalSlotStatus.Refused ||
    s === VitalSlotStatus.NotRising ||
    s === VitalSlotStatus.Unmeasurable ||
    s === VitalSlotStatus.Out ||
    s === VitalSlotStatus.Leave
  ) {
    return s
  }
  // 中文别名（宿主或录入直接写中文时）
  switch (s) {
    case '拒测':
      return VitalSlotStatus.Refused
    case '不升':
      return VitalSlotStatus.NotRising
    case '测不出':
      return VitalSlotStatus.Unmeasurable
    case '外出':
      return VitalSlotStatus.Out
    case '请假':
      return VitalSlotStatus.Leave
    default:
      return VitalSlotStatus.None
  }
}

export function hasVitalSlotStatus(status: VitalSlotStatus | undefined | null): boolean {
  return !!status && status !== VitalSlotStatus.None
}

/** 格内竖写文案 */
export function vitalSlotStatusLabel(status: VitalSlotStatus): string | null {
  switch (status) {
    case VitalSlotStatus.NotRising:
      return '不升'
    case VitalSlotStatus.Refused:
      return '拒测'
    case VitalSlotStatus.Out:
      return '外出'
    case VitalSlotStatus.Unmeasurable:
      return '测不出'
    case VitalSlotStatus.Leave:
      return '请假'
    default:
      return null
  }
}

/** 不升画在 35℃ 上方；其余在 40–42℃ 顶带 */
export function isStatusBelow35(status: VitalSlotStatus): boolean {
  return status === VitalSlotStatus.NotRising
}

export const STATUS_MARK_COLOR = COLORS.red

/** chart 积木：状态档是否断开温/脉连线（默认开） */
export function resolveBreakOnStatus(
  props?: Record<string, string | number | boolean> | null,
): boolean {
  const v = props?.breakOnStatus
  if (v === false || v === 'false' || v === 0 || v === '0') {
    return false
  }
  return true
}
