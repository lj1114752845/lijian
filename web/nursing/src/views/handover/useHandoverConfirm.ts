/**
 * 交班「确认弹窗」的开关与倒计时（业务：确认交班/接班前留 3 秒反悔期）。
 * 只负责弹窗状态与文案；提交动作仍在页面（含保存→提交→刷新链路）。
 */
import { computed, onUnmounted, ref, type Ref } from 'vue'
import type { HandShiftDetail } from '../../types/handover'

export type ConfirmKind = 'submit' | 'accept'

export interface HandoverConfirmDeps {
  detail: Ref<HandShiftDetail | null>
  currentUserName: Ref<string>
}

export function useHandoverConfirm(deps: HandoverConfirmDeps) {
  const showConfirm = ref(false)
  const confirmKind = ref<ConfirmKind>('submit')
  const confirmCountdown = ref(0)
  let confirmTimer: ReturnType<typeof setInterval> | null = null

  const confirmTitle = computed(() =>
    confirmKind.value === 'submit' ? '确认交班' : '确认接班',
  )

  const confirmFromName = computed(() => {
    if (confirmKind.value === 'submit') return deps.currentUserName.value
    return deps.detail.value?.shift.fromName || '—'
  })

  const confirmToName = computed(() => {
    if (confirmKind.value === 'accept') return deps.currentUserName.value
    return deps.detail.value?.shift.toName || '待接班护士确认'
  })

  const confirmPositiveText = computed(() => {
    if (confirmCountdown.value > 0) return `确认（${confirmCountdown.value}）`
    return '确认'
  })

  function clearConfirmTimer() {
    if (confirmTimer != null) {
      clearInterval(confirmTimer)
      confirmTimer = null
    }
  }

  function openConfirm(kind: ConfirmKind) {
    confirmKind.value = kind
    confirmCountdown.value = 3
    showConfirm.value = true
    clearConfirmTimer()
    confirmTimer = setInterval(() => {
      if (confirmCountdown.value <= 1) {
        confirmCountdown.value = 0
        clearConfirmTimer()
        return
      }
      confirmCountdown.value -= 1
    }, 1000)
  }

  function closeConfirm() {
    showConfirm.value = false
    clearConfirmTimer()
    confirmCountdown.value = 0
  }

  onUnmounted(clearConfirmTimer)

  return {
    showConfirm,
    confirmKind,
    confirmCountdown,
    confirmTitle,
    confirmFromName,
    confirmToName,
    confirmPositiveText,
    openConfirm,
    closeConfirm,
    clearConfirmTimer,
  }
}
