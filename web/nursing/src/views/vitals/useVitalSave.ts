/**
 * 录入保存与会话时限（业务：体温单「能不能改 / 怎么存」）：
 * 编辑窗口判定（近 N 小时）、覆盖确认、体征与日项目写入、保存中状态。
 * 数据加载与刷新由页面通过 reload 回调提供，避免本模块反向依赖周数据装载逻辑。
 */
import { computed, ref, type Ref } from 'vue'
import { useDialog, useMessage } from 'naive-ui'
import { createVital, upsertVitalDay, type TempSheetWeekDto, type VitalDayItem } from '../../api/vitals'
import { UI_TO_ENTRY_MODE, type TimeMode } from './options'
import type { SlotDraft } from './demoFill'
import { findSlotAtMinute, fmtDate, recordTimeIso } from './timeUtils'

export interface VitalSaveDeps {
  cureNo: Ref<string>
  selectedDate: Ref<string | null>
  selectedHour: Ref<number | null>
  selectedMinute: Ref<number>
  timeMode: Ref<TimeMode>
  weekDto: Ref<TempSheetWeekDto | null>
  slotForm: Ref<SlotDraft>
  extraForm: Ref<Record<string, string>>
  extraItems: Ref<Array<{ code: string }>>
  dayItems: Ref<VitalDayItem[]>
  dayForm: Ref<{ values: Record<string, string>; value1: Record<string, string> }>
  /** 体征/日项目是否参与录入（按体征项目录启停） */
  chartEnabled: (code: string) => boolean
  /** 保存成功后重新加载周数据 */
  reload: () => void | Promise<void>
}

export function useVitalSave(deps: VitalSaveDeps) {
  const message = useMessage()
  const dialog = useDialog()

  const saving = ref(false)

  /** 系统配置 VITAL/EDIT_WINDOW_HOURS；周接口下发，缺省 12 */
  const editWindowHours = computed(() => {
    const h = deps.weekDto.value?.editWindowHours
    return typeof h === 'number' && h > 0 ? h : 12
  })

  const editNotBeforeMs = computed(() => {
    const raw = deps.weekDto.value?.editNotBefore?.trim()
    if (raw) {
      const t = Date.parse(raw)
      if (Number.isFinite(t)) return t
    }
    return Date.now() - editWindowHours.value * 3600_000
  })

  const selectedSlotMs = computed(() => {
    if (!deps.selectedDate.value || deps.selectedHour.value == null) return null
    const minute = deps.timeMode.value === 'free' ? deps.selectedMinute.value : 0
    const t = Date.parse(recordTimeIso(deps.selectedDate.value, deps.selectedHour.value, minute))
    return Number.isFinite(t) ? t : null
  })

  const slotEditable = computed(() => {
    const t = selectedSlotMs.value
    if (t == null) return false
    return t >= editNotBeforeMs.value
  })

  const dayEditable = computed(() => {
    if (!deps.selectedDate.value) return false
    return deps.selectedDate.value >= fmtDate(editNotBeforeMs.value)
  })

  const canSaveSlot = computed(() => slotEditable.value)
  const canSaveDay = computed(() => dayEditable.value)

  const showEditLockTip = computed(
    () =>
      (!!deps.selectedDate.value && deps.selectedHour.value != null && !slotEditable.value) ||
      (!!deps.selectedDate.value && !dayEditable.value),
  )

  const editLockMessage = computed(() => `超出修改时限（近${editWindowHours.value}小时）`)

  const slotGroupCount = computed(() => {
    const day = deps.weekDto.value?.days.find((d) => d.date === deps.selectedDate.value)
    if (!day || deps.selectedHour.value == null) return 0
    // 覆盖只发生在同一分钟；同格其它分钟是新增记录，不提示覆盖
    const minute = deps.timeMode.value === 'free' ? deps.selectedMinute.value : 0
    return findSlotAtMinute(day, deps.selectedHour.value, minute) ? 1 : 0
  })

  const dayGroupCount = computed(() => {
    const day = deps.weekDto.value?.days.find((d) => d.date === deps.selectedDate.value)
    return day?.dayGroupCount ?? 0
  })

  function confirmOverwrite(kindLabel: string, existingCount: number): Promise<boolean> {
    if (existingCount < 1) return Promise.resolve(true)
    return new Promise((resolve) => {
      dialog.warning({
        title: '确认覆盖',
        content: `该${kindLabel}已有 ${existingCount} 组记录。保存将写入档位整点并成为最新显示（旧组仍可在录入记录中查看）。是否继续？`,
        positiveText: '确认保存',
        negativeText: '取消',
        onPositiveClick: () => resolve(true),
        onNegativeClick: () => resolve(false),
        onClose: () => resolve(false),
      })
    })
  }

  function resolveSlotSaveHour(): { hour: number; minute: number } | null {
    if (!deps.selectedDate.value || deps.selectedHour.value == null) return null
    const hour = deps.selectedHour.value
    // 常规/24小时固定整点；自由时间保留分钟，不再归到常规时点
    const minute = deps.timeMode.value === 'free' ? deps.selectedMinute.value : 0
    return { hour, minute }
  }

  /** 体征是否有实际录入：数值项任一有值，或状态非「正常」。测温部位单独不算。 */
  function hasSlotEntry(): boolean {
    const f = deps.slotForm.value
    const status = (f.slotStatus || '').trim()
    if (status && status !== 'none') return true
    if (deps.chartEnabled('temp') && (f.temperature != null || f.temperature2 != null)) return true
    if (deps.chartEnabled('pulse') && f.pulse != null) return true
    if (deps.chartEnabled('resp') && f.respiration != null) return true
    if (deps.chartEnabled('hr') && f.heartRate != null) return true
    if (deps.chartEnabled('pain') && f.painScore != null) return true
    if (deps.chartEnabled('bp') && (f.sbp != null || f.dbp != null)) return true
    for (const item of deps.extraItems.value) {
      if ((deps.extraForm.value[item.code] || '').trim()) return true
    }
    return false
  }

  /** 日项目是否有实际录入：启用条目的 value / value1 任一非空（0 算有效）。 */
  function hasDayEntry(): boolean {
    for (const item of deps.dayItems.value) {
      const v = (deps.dayForm.value.values[item.code] || '').trim()
      const v1 = (deps.dayForm.value.value1[item.code] || '').trim()
      if (v || v1) return true
    }
    return false
  }

  async function onSaveSlot() {
    if (!deps.cureNo.value || !deps.selectedDate.value) {
      message.warning('请先选择日期与时点')
      return
    }
    if (!canSaveSlot.value) {
      message.warning(editLockMessage.value)
      return
    }
    const slotTime = resolveSlotSaveHour()
    if (!slotTime) {
      message.warning('请先选择时点')
      return
    }
    const { hour, minute } = slotTime
    if (!hasSlotEntry()) {
      message.warning('请至少录入一项体征后再保存')
      return
    }
    if (!(await confirmOverwrite('体征档', slotGroupCount.value))) return
    saving.value = true
    try {
      const extras = deps.extraItems.value
        .map((item) => ({
          code: item.code,
          value: (deps.extraForm.value[item.code] || '').trim() || null,
        }))
        .filter((x) => x.value != null)
      await createVital({
        cureNo: deps.cureNo.value,
        recordTime: recordTimeIso(deps.selectedDate.value, hour, minute),
        entryMode: UI_TO_ENTRY_MODE[deps.timeMode.value],
        ...deps.slotForm.value,
        extras,
      })
      message.success('已保存体征')
      await deps.reload()
    } catch (e) {
      message.error(e instanceof Error ? e.message : '保存体征失败')
    } finally {
      saving.value = false
    }
  }

  async function onSaveDay() {
    if (!deps.cureNo.value || !deps.selectedDate.value) {
      message.warning('请先选择日期')
      return
    }
    if (!canSaveDay.value) {
      message.warning(editLockMessage.value)
      return
    }
    if (!hasDayEntry()) {
      message.warning('请至少录入一项日项目后再保存')
      return
    }
    saving.value = true
    try {
      const values = deps.dayItems.value.map((item) => ({
        code: item.code,
        value: (deps.dayForm.value.values[item.code] || '').trim() || null,
        value1: (deps.dayForm.value.value1[item.code] || '').trim() || null,
      }))
      await upsertVitalDay({
        cureNo: deps.cureNo.value,
        recordDate: deps.selectedDate.value,
        values,
      })
      message.success('已保存日项目')
      await deps.reload()
    } catch (e) {
      message.error(e instanceof Error ? e.message : '保存日项目失败')
    } finally {
      saving.value = false
    }
  }

  return {
    saving,
    editWindowHours,
    editNotBeforeMs,
    selectedSlotMs,
    slotEditable,
    dayEditable,
    canSaveSlot,
    canSaveDay,
    showEditLockTip,
    editLockMessage,
    slotGroupCount,
    dayGroupCount,
    onSaveSlot,
    onSaveDay,
  }
}
