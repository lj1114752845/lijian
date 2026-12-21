/**
 * 录入会话（业务：用户当前看哪一档、填的是哪一档）：
 * 默认时点模式、选中日期/时点收敛、按选中档回填草稿、从录入记录回填。
 * 只处理「选择与会话」，保存见 useVitalSave，数据装配见 useVitalWeek。
 */
import type { Ref } from 'vue'
import { useMessage } from 'naive-ui'
import {
  fetchVitalGroups,
  type TempSheetSlotDto,
  type TempSheetWeekDto,
  type VitalGroup,
  type VitalGroupKind,
} from '../../api/vitals'
import { ENTRY_MODE_TO_UI, type TimeMode } from './options'
import { businessTodayYmd, defaultDateInWeek } from './useVitalWeek'
import { numOrNull } from './useVitalDraft'
import { findSlotAtMinute } from './timeUtils'
import type { SlotDraft } from './demoFill'

export interface VitalSessionDeps {
  cureNo: Ref<string>
  weekDto: Ref<TempSheetWeekDto | null>
  timeModeOptions: Ref<{ label: string; value: string }[]>
  entryModeInitialized: Ref<boolean>
  timeMode: Ref<TimeMode>
  routineHours: Ref<number[]>
  selectedDate: Ref<string | null>
  selectedHour: Ref<number | null>
  selectedMinute: Ref<number>
  freeTimeTs: Ref<number | null>
  slotForm: Ref<SlotDraft>
  extraForm: Ref<Record<string, string>>
  dayForm: Ref<{ values: Record<string, string>; value1: Record<string, string> }>
  entryTab: Ref<'vitals' | 'day'>
  historyKind: Ref<VitalGroupKind>
  historyOpen: Ref<boolean>
  /** 自由时间：由时分回推 NTimePicker 用的时间戳 */
  syncFreeTimeFromClock: (hour: number, minute: number) => void
  hydrateSlotForm: (slot?: TempSheetSlotDto | null) => void
  hydrateDayFormIfDateChanged: (date: string | null) => void
}

export function useVitalSession(deps: VitalSessionDeps) {
  const message = useMessage()
  let hydrateSeq = 0

  /** 默认模式 = 元数据第一个启用项；之后仅在当前模式被停用时回落 */
  function applyDefaultEntryMode() {
    const opts = deps.timeModeOptions.value
    const first = opts[0]?.value as TimeMode | undefined
    if (!deps.entryModeInitialized.value) {
      if (first) deps.timeMode.value = first
      deps.entryModeInitialized.value = true
      return
    }
    if (first && !opts.some((o) => o.value === deps.timeMode.value)) {
      deps.timeMode.value = first
    }
  }

  function ensureSelection(opts?: { resetDate?: boolean }) {
    const days = deps.weekDto.value?.days ?? []
    if (!days.length) {
      deps.selectedDate.value = null
      deps.selectedHour.value = null
      deps.selectedMinute.value = 0
      deps.freeTimeTs.value = null
      return
    }
    const today = businessTodayYmd()
    const needDate =
      opts?.resetDate ||
      !deps.selectedDate.value ||
      !days.some((d) => d.date === deps.selectedDate.value) ||
      deps.selectedDate.value > today
    if (needDate) {
      deps.selectedDate.value = defaultDateInWeek(days)
    }

    const now = new Date()
    if (deps.timeMode.value === 'free') {
      const h =
        deps.selectedHour.value != null &&
        deps.selectedHour.value >= 0 &&
        deps.selectedHour.value <= 23
          ? deps.selectedHour.value
          : now.getHours()
      const m =
        deps.selectedMinute.value >= 0 && deps.selectedMinute.value <= 59
          ? deps.selectedMinute.value
          : now.getMinutes()
      deps.syncFreeTimeFromClock(h, m)
      return
    }

    deps.selectedMinute.value = 0
    deps.freeTimeTs.value = null
    const hours =
      deps.timeMode.value === 'h24'
        ? Array.from({ length: 24 }, (_, h) => h)
        : deps.routineHours.value
    if (!hours.length) {
      deps.selectedHour.value = null
      return
    }
    if (deps.selectedHour.value == null || !hours.includes(deps.selectedHour.value)) {
      const nowH = now.getHours()
      deps.selectedHour.value = hours.reduce((best, h) =>
        Math.abs(h - nowH) < Math.abs(best - nowH) ? h : best,
      )
    }
  }

  /** 自由时间/24小时按实际时分精确回查；常规档按 HH:00 精确回填。 */
  async function hydrateFromSelection() {
    const seq = ++hydrateSeq
    // 自由时间按分钟、24 小时按整点精确回查；常规档用周数据精确到整点
    if (
      (deps.timeMode.value === 'free' || deps.timeMode.value === 'h24') &&
      deps.selectedDate.value &&
      deps.selectedHour.value != null
    ) {
      try {
        const groups = await fetchVitalGroups({
          cureNo: deps.cureNo.value,
          kind: 'SLOT',
          date: deps.selectedDate.value,
          hour: deps.selectedHour.value,
          minute: deps.timeMode.value === 'free' ? deps.selectedMinute.value : 0,
        })
        if (seq !== hydrateSeq) return
        const latest = groups.find((g) => g.latest) ?? groups[0]
        deps.hydrateSlotForm(
          latest
            ? {
                hour: deps.selectedHour.value,
                status: latest.slotStatus ?? 'none',
                temperature: latest.temperature ?? null,
                temperature2: latest.temperature2 ?? null,
                tempRoute: latest.tempRoute ?? null,
                pulse: latest.pulse ?? null,
                respiration: latest.respiration ?? null,
                heartRate: latest.heartRate ?? null,
                painScore: latest.painScore ?? null,
                sbp: latest.sbp ?? null,
                dbp: latest.dbp ?? null,
                extras: (latest.values ?? []).map((v) => ({
                  code: v.code,
                  value: v.value,
                  value1: v.value1,
                })),
              }
            : null,
        )
      } catch {
        if (seq === hydrateSeq) deps.hydrateSlotForm(null)
      }
      deps.hydrateDayFormIfDateChanged(deps.selectedDate.value)
      return
    }
    const day = deps.weekDto.value?.days.find((d) => d.date === deps.selectedDate.value)
    // 常规档只认该整点那一组，绝不用同格其它分钟的数据顶替
    const slot =
      deps.selectedHour.value == null
        ? undefined
        : findSlotAtMinute(day, deps.selectedHour.value, 0)
    deps.hydrateSlotForm(slot)
    deps.hydrateDayFormIfDateChanged(deps.selectedDate.value)
  }

  /** 选中历史组 → 回填表单，可改后保存（仍写入新组） */
  function applyHistoryGroup(g: VitalGroup) {
    if (deps.historyKind.value === 'SLOT' || deps.historyKind.value === 'BP') {
      if (g.hour != null) {
        const t = Date.parse(g.recordTime || '')
        const d = Number.isFinite(t) ? new Date(t) : null
        // 回填实际保存时点（不可用归桶档位，否则 00:00 会回填成前一日 22:00）
        const hh = d ? d.getHours() : g.hour
        const mm = d ? d.getMinutes() : 0
        deps.selectedHour.value = hh
        deps.selectedMinute.value = mm
        // 优先用记录里存的录入模式；老数据没有时才按时分推断
        const recorded = g.entryMode
          ? ENTRY_MODE_TO_UI[String(g.entryMode).trim().toUpperCase()]
          : undefined
        const mode =
          recorded && deps.timeModeOptions.value.some((o) => o.value === recorded)
            ? recorded
            : null
        if (mode === 'free') {
          deps.timeMode.value = 'free'
          deps.syncFreeTimeFromClock(hh, mm)
        } else if (mode === 'routine' || mode === 'h24') {
          deps.timeMode.value = mode
          deps.freeTimeTs.value = null
        } else if (mm !== 0) {
          deps.timeMode.value = 'free'
          deps.syncFreeTimeFromClock(hh, mm)
        } else if (deps.routineHours.value.includes(hh)) {
          deps.timeMode.value = 'routine'
          deps.freeTimeTs.value = null
        } else {
          // 24 小时模式的非固定档（0/1/3/4…）走 h24，避免被归到最近常规档
          deps.timeMode.value = 'h24'
          deps.freeTimeTs.value = null
        }
      }
      deps.slotForm.value = {
        slotStatus: g.slotStatus ?? 'none',
        temperature: numOrNull(g.temperature),
        temperature2: numOrNull(g.temperature2),
        tempRoute: g.tempRoute ?? 'axillary',
        pulse: numOrNull(g.pulse),
        respiration: numOrNull(g.respiration),
        heartRate: numOrNull(g.heartRate),
        painScore: numOrNull(g.painScore),
        sbp: numOrNull(g.sbp),
        dbp: numOrNull(g.dbp),
      }
      const extras: Record<string, string> = {}
      for (const row of g.values ?? []) {
        extras[row.code] = row.value ?? ''
      }
      deps.extraForm.value = extras
      deps.entryTab.value = 'vitals'
      message.success('已回填体征，可修改后保存')
    } else {
      const values: Record<string, string> = {}
      const value1: Record<string, string> = {}
      for (const row of g.values ?? []) {
        values[row.code] = row.value ?? ''
        if (row.value1) value1[row.code] = row.value1
      }
      deps.dayForm.value = { values, value1 }
      deps.entryTab.value = 'day'
      message.success('已回填日项目，可修改后保存')
    }
    deps.historyOpen.value = false
  }

  return { applyDefaultEntryMode, ensureSelection, hydrateFromSelection, applyHistoryGroup }
}
