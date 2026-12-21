/**
 * 交班「保存草稿」（业务：把这一班改过的病人行与综述落库）。
 * 只提交与基线不同的病人行；保存成功后回写更新时间与基线，列表行同步更新。
 * 「确认交班/接班」的提交动作留在页面（含确认弹窗与倒计时）。
 */
import type { Ref } from 'vue'
import { useMessage } from 'naive-ui'
import { ApiError } from '../../api/http'
import { saveHandShift } from '../../api/handover'
import type { HandShiftDetail, HandShiftSummary } from '../../types/handover'
import type { PatientEditDraft } from './useHandoverDraft'

export interface HandoverSaveDeps {
  detail: Ref<HandShiftDetail | null>
  editable: Ref<boolean>
  loading: Ref<boolean>
  shifts: Ref<HandShiftSummary[]>
  patientBaseline: Ref<Record<number, string>>
  patientDraftKey: (p: HandShiftDetail['patients'][number]) => string
  patientEditDraft: (p: HandShiftDetail['patients'][number]) => PatientEditDraft
  validateRequiredFields: () => boolean
  markEditClean: () => void
}

export function useHandoverSave(deps: HandoverSaveDeps) {
  const message = useMessage()

  async function saveDraftChanges(): Promise<boolean> {
    if (!deps.detail.value || !deps.editable.value) return true
    if (!deps.validateRequiredFields()) return false
    const shiftId = deps.detail.value.shift.id
    const changed = deps.detail.value.patients
      .filter((p) => deps.patientBaseline.value[p.id] !== deps.patientDraftKey(p))
      .map((p) => ({ id: p.id, ...deps.patientEditDraft(p) }))
    try {
      const res = await saveHandShift(shiftId, {
        summary: deps.detail.value.shift.summary,
        patients: changed,
      })
      const savedAt = res.savedAt
      const updateName = res.updateName
      deps.detail.value.shift.updateTime = savedAt
      deps.detail.value.shift.updateName = updateName
      const row = deps.shifts.value.find((s) => s.id === shiftId)
      if (row) {
        row.summary = deps.detail.value.shift.summary
        row.updateTime = savedAt
        row.updateName = updateName
      }
      for (const p of deps.detail.value.patients) {
        if (!changed.some((c) => c.id === p.id)) continue
        p.updateTime = savedAt
        p.updateName = updateName
      }
      deps.markEditClean()
      return true
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : '保存失败，未提交')
      return false
    }
  }

  /** 已接班后仍有 handover:edit-confirmed 权限时，提供显式保存入口 */
  async function onSaveConfirmed() {
    if (!deps.detail.value || !deps.editable.value) return
    deps.loading.value = true
    try {
      if (await saveDraftChanges()) {
        message.success('已保存修改')
      }
    } finally {
      deps.loading.value = false
    }
  }

  return { saveDraftChanges, onSaveConfirmed }
}
