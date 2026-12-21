/**
 * 交班「提交/接班/作废」链（业务：确认交班后数据走向）。
 * 统一顺序：先保存草稿（失败即中止）→ 提交或接班 → 刷新列表与关注项 → 关弹窗。
 */
import type { Ref } from 'vue'
import { useMessage } from 'naive-ui'
import { ApiError } from '../../api/http'
import { acceptHandShift, cancelHandShift, submitHandShift } from '../../api/handover'
import type { HandFocus, HandShiftDetail } from '../../types/handover'
import type { ConfirmKind } from './useHandoverConfirm'

export interface HandoverSubmitDeps {
  detail: Ref<HandShiftDetail | null>
  loading: Ref<boolean>
  focus: Ref<HandFocus | null>
  selectedPatientId: Ref<number | null>
  confirmKind: Ref<ConfirmKind>
  confirmCountdown: Ref<number>
  saveDraftChanges: () => Promise<boolean>
  markEditClean: () => void
  closeConfirm: () => void
  resetBaselines: () => void
  loadShifts: () => Promise<void>
  loadFocus: (id: number) => Promise<void>
}

export function useHandoverSubmit(deps: HandoverSubmitDeps) {
  const message = useMessage()

  async function doConfirm() {
    if (deps.confirmCountdown.value > 0 || !deps.detail.value) return false
    deps.loading.value = true
    try {
      // 确认交班/接班时先汇总保存；保存失败则不提交
      if (!(await deps.saveDraftChanges())) return false
      if (deps.confirmKind.value === 'submit') {
        deps.detail.value = await submitHandShift(deps.detail.value.shift.id)
        message.success('已确认交班')
      } else {
        deps.detail.value = await acceptHandShift(deps.detail.value.shift.id)
        message.success('已确认接班')
      }
      deps.markEditClean()
      await deps.loadShifts()
      await deps.loadFocus(deps.detail.value.shift.id)
      deps.closeConfirm()
    } catch (e) {
      message.error(
        e instanceof ApiError
          ? e.message
          : deps.confirmKind.value === 'submit'
            ? '交班失败'
            : '接班失败',
      )
      return false
    } finally {
      deps.loading.value = false
    }
  }

  async function onCancel() {
    if (!deps.detail.value) return
    deps.loading.value = true
    try {
      await cancelHandShift(deps.detail.value.shift.id)
      deps.detail.value = null
      deps.selectedPatientId.value = null
      deps.resetBaselines()
      deps.focus.value = null
      await deps.loadShifts()
      message.success('已作废')
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : '作废失败')
    } finally {
      deps.loading.value = false
    }
  }

  return { doConfirm, onCancel }
}
