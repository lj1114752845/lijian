/**
 * 录入草稿（业务：体温单「当前这一档填什么」）：
 * 空表单构造、从周数据/历史记录回填体征与日项目、按日期判断是否重建日项目草稿。
 * 只操作草稿，不碰保存与加载。
 */
import type { Ref } from 'vue'
import type { TempSheetSlotDto, TempSheetWeekDto } from '../../api/vitals'
import { shouldRehydrateDayForm } from '../../sheet/dayFormHydrate'
import type { SlotDraft } from './demoFill'

export interface VitalDraftDeps {
  weekDto: Ref<TempSheetWeekDto | null>
  slotForm: Ref<SlotDraft>
  /** 日项目草稿：按配置 code */
  dayForm: Ref<{ values: Record<string, string>; value1: Record<string, string> }>
  /** 07a-H1：已 hydrate 的日期 */
  dayFormHydratedDate: Ref<string | null>
  extraForm: Ref<Record<string, string>>
}

export function numOrNull(v: unknown): number | null {
  if (v == null || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}

export function emptySlotForm(): SlotDraft {
  return {
    slotStatus: 'none',
    temperature: null,
    temperature2: null,
    tempRoute: 'axillary',
    pulse: null,
    respiration: null,
    heartRate: null,
    painScore: null,
    sbp: null,
    dbp: null,
  }
}

export function emptyDayForm(): { values: Record<string, string>; value1: Record<string, string> } {
  return { values: {}, value1: {} }
}

export function useVitalDraft(deps: VitalDraftDeps) {
  function hydrateSlotForm(slot?: TempSheetSlotDto | null) {
    deps.extraForm.value = {}
    if (!slot) {
      deps.slotForm.value = emptySlotForm()
      return
    }
    deps.slotForm.value = {
      slotStatus: slot.status ?? 'none',
      temperature: numOrNull(slot.temperature),
      temperature2: numOrNull(slot.temperature2),
      tempRoute: slot.tempRoute ?? 'axillary',
      pulse: numOrNull(slot.pulse),
      respiration: numOrNull(slot.respiration),
      heartRate: numOrNull(slot.heartRate),
      painScore: numOrNull(slot.painScore),
      sbp: numOrNull(slot.sbp),
      dbp: numOrNull(slot.dbp),
    }
    const extras: Record<string, string> = {}
    for (const row of slot.extras ?? []) {
      if (row?.code) extras[row.code] = row.value ?? ''
    }
    deps.extraForm.value = extras
  }

  function hydrateDayForm(date: string | null) {
    const d = deps.weekDto.value?.days.find((x) => x.date === date)
    if (!d) {
      deps.dayForm.value = emptyDayForm()
      return
    }
    const values: Record<string, string> = {}
    const value1: Record<string, string> = {}
    if (d.values?.length) {
      for (const row of d.values) {
        values[row.code] = row.value ?? ''
        if (row.value1) value1[row.code] = row.value1
      }
    }
    deps.dayForm.value = { values, value1 }
  }

  /** 07a-H1：仅日期变化才重建日项目表单；同日切时点/分钟保留未保存草稿。 */
  function hydrateDayFormIfDateChanged(date: string | null) {
    if (!shouldRehydrateDayForm(deps.dayFormHydratedDate.value, date)) return
    deps.dayFormHydratedDate.value = date
    hydrateDayForm(date)
  }

  return { emptySlotForm, emptyDayForm, numOrNull, hydrateSlotForm, hydrateDayForm, hydrateDayFormIfDateChanged }
}

