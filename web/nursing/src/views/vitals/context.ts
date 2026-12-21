/**
 * 体温单页面上下文：VitalsView 提供，右侧「体征 / 日项目」面板注入使用。
 * 只放面板真正需要的字段，避免把整页状态当全局仓库。
 */
import { inject, type InjectionKey, type Ref } from 'vue'
import type { VitalDayItem, VitalGroupKind, VitalSignItem } from '../../api/vitals'
import type { ITemperatureChartData, LayoutStructureNode } from '../../sheet/tempChartHost'

export interface VitalsContext {
  /* —— 通用 —— */
  cureNo: Ref<string>
  selectedDate: Ref<string | null>
  isDev: boolean
  editLockMessage: Ref<string>

  /* —— 体温单展示 —— */
  chartData: Ref<ITemperatureChartData>
  layout: Ref<LayoutStructureNode>
  revision: Ref<number>

  /* —— 体征面板 —— */
  selectedHour: Ref<number | null>
  freeTimeTs: Ref<number | null>
  timeMode: Ref<'routine' | 'free' | 'h24'>
  timeModeOptions: Ref<{ label: string; value: string }[]>
  hourOptions: Ref<{ label: string; value: number }[]>
  onFreeTimePick: (v: number | null) => void
  slotForm: Ref<{
    slotStatus: string | null
    temperature: number | null
    temperature2: number | null
    tempRoute: string | null
    pulse: number | null
    respiration: number | null
    heartRate: number | null
    painScore: number | null
    sbp: number | null
    dbp: number | null
  }>
  extraForm: Ref<Record<string, string>>
  extraItems: Ref<VitalSignItem[]>
  chartEnabled: (code: string) => boolean
  numOrNull: (raw: string | undefined | null) => number | null
  slotEditable: Ref<boolean>
  openHistory: (kind: VitalGroupKind) => void | Promise<void>
  fillDemoVitals: () => void
  /** 体征 / 日项目语音录入；scope 只取当前面板字段 */
  openVitalVoice: (scope: 'slot' | 'day') => void

  /* —— 日项目面板 —— */
  dayEditable: Ref<boolean>
  selectedDaySummary: Ref<string>
  dayItems: Ref<VitalDayItem[]>
  dayForm: Ref<{ values: Record<string, string>; value1: Record<string, string> }>
  weightItem: Ref<VitalDayItem | undefined>
  weightNoteSuggestOptions: { label: string; value: string }[]
  showIoPull: Ref<boolean>
  pullingIo: Ref<boolean>
  showAllergyPull: Ref<boolean>
  pullingAllergy: Ref<boolean>
  openIoPullModal: () => void
  pullAllergySuggest: () => void
  fillDemoDay: () => void
  dayWidget: (item: VitalDayItem) => string
  dayChartKey: (item: VitalDayItem) => string
  dayNumberOf: (code: string) => number | null
  daySuggestOptions: (item: VitalDayItem) => { label: string; value: string }[]
  setDayValue: (code: string, value: string) => void
  setDayValue1: (code: string, value: string) => void
  setDayNumber: (code: string, value: number | null) => void
  metricBound: (code: string) => { min?: number; max?: number }
}

export const VitalsContextKey: InjectionKey<VitalsContext> = Symbol('vitals-context')

export function useVitalsContext(): VitalsContext {
  const ctx = inject(VitalsContextKey)
  if (!ctx) throw new Error('VitalsContext 未提供：面板须置于 VitalsView 内')
  return ctx
}
