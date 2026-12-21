import { describe, expect, it } from 'vitest'
import { ref } from 'vue'
import type { TempSheetWeekDto, VitalDayItem } from '../../api/vitals'
import { weekApiToChartData } from '../../sheet/tempChartHost'
import type { SlotDraft } from './demoFill'
import { useVitalChartLive } from './useVitalChartLive'

function emptySlot(): SlotDraft {
  return {
    slotStatus: 'none',
    temperature: null,
    temperature2: null,
    tempRoute: null,
    pulse: null,
    respiration: null,
    heartRate: null,
    painScore: null,
    sbp: null,
    dbp: null,
  }
}

function createLive(days: TempSheetWeekDto['days']) {
  const weekDto = ref<TempSheetWeekDto | null>({ days })
  const savedChartData = ref(weekApiToChartData(weekDto.value))
  const live = useVitalChartLive({
    weekDto,
    savedChartData,
    weekDates: ref(days.map((day) => day.date)),
    selectedDate: ref(days[0]?.date ?? null),
    selectedHour: ref(6),
    selectedMinute: ref(0),
    timeMode: ref<'routine'>('routine'),
    slotForm: ref<SlotDraft>(emptySlot()),
    dayForm: ref({ values: {}, value1: {} }),
    dayItems: ref<VitalDayItem[]>([]),
    hospitalName: ref(''),
  })
  return live.chartData
}

describe('useVitalChartLive blood pressure contract', () => {
  it('does not derive bottom blood pressure from legacy slot fields', () => {
    const chartData = createLive([
      {
        date: '2026-10-01',
        bpReadings: [],
        slots: [{ hour: 18, sbp: 190, dbp: 120 }],
      },
    ])

    expect(chartData.value.bottom.bloodPressure?.[0]).toBeUndefined()
  })

  it('keeps the current bpReadings when the draft has no blood pressure', () => {
    const chartData = createLive([
      {
        date: '2026-10-01',
        bpReadings: [
          { sbp: 120, dbp: 80 },
          { sbp: 130, dbp: 85 },
        ],
        slots: [{ hour: 6, sbp: 999, dbp: 999 }],
      },
    ])

    expect(chartData.value.bottom.bloodPressure?.[0]).toEqual(['120/80', '130/85'])
  })
})
