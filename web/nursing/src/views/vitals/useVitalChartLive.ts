/**
 * 体温单实时预览：未保存草稿叠到画布，含当日已存血压分桶合并。
 */
import { computed, ref, type Ref } from 'vue'
import {
  mergeDraftIntoChartData,
  withHospitalBranding,
  type ITemperatureChartData,
  type VitalBpDraft,
} from '../../sheet/tempChartHost'
import type { TempSheetWeekDto, VitalDayItem } from '../../api/vitals'
import type { TimeMode } from './options'
import type { SlotDraft } from './demoFill'

export function useVitalChartLive(opts: {
  weekDto: Ref<TempSheetWeekDto | null>
  savedChartData: Ref<ITemperatureChartData>
  weekDates: Ref<string[]>
  selectedDate: Ref<string | null>
  selectedHour: Ref<number | null>
  selectedMinute: Ref<number>
  timeMode: Ref<TimeMode>
  slotForm: Ref<SlotDraft>
  dayForm: Ref<{ values: Record<string, string>; value1: Record<string, string> }>
  dayItems: Ref<VitalDayItem[]>
  hospitalName: Ref<string>
}) {
  /** 实时预览：录入未保存也叠到左侧画布 */
  const livePreview = ref(true)

  /** 当日已存血压（2 个区间：[00,12) / [12,24)），预览时与当前草稿合并 */
  const savedBpByBucket = computed(() => {
    const map: Record<number, VitalBpDraft> = {}
    const day = opts.weekDto.value?.days.find((d) => d.date === opts.selectedDate.value)
    if (!day) return map
    day.bpReadings.slice(0, 2).forEach((r, i) => {
      if (r.sbp != null || r.dbp != null) {
        map[i] = { sbp: r.sbp ?? null, dbp: r.dbp ?? null }
      }
    })
    return map
  })

  const chartData = computed(() => {
    const base = !livePreview.value
      ? opts.savedChartData.value
      : mergeDraftIntoChartData(opts.savedChartData.value, {
          weekDates: opts.weekDates.value,
          date: opts.selectedDate.value,
          hour: opts.selectedHour.value,
          slot: opts.slotForm.value,
          day: opts.dayForm.value,
          minute: opts.timeMode.value === 'free' ? opts.selectedMinute.value : 0,
          bpByBucket: savedBpByBucket.value,
          dayItems: opts.dayItems.value,
        })
    return withHospitalBranding(base, opts.hospitalName.value)
  })

  return { livePreview, chartData }
}
