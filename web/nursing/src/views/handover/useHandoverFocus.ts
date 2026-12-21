/**
 * 交班「系统关注项」（业务：本班有哪些需要提醒的异常，只读聚合）。
 * 由后端规则汇总生成，护理端只负责展示、折叠、点击定位病人与手动重算。
 */
import { computed, ref, type Ref } from 'vue'
import { useMessage } from 'naive-ui'
import { ApiError } from '../../api/http'
import { getHandFocus, refreshHandFocus } from '../../api/handover'
import type { HandFocus, HandFocusItem, HandShiftDetail } from '../../types/handover'
import { formatDateTime } from '../../utils/format'

export interface HandoverFocusDeps {
  detail: Ref<HandShiftDetail | null>
  selectedPatientId: Ref<number | null>
}

export function useHandoverFocus(deps: HandoverFocusDeps) {
  const message = useMessage()

  /** 系统关注项：只读聚合结果 */
  const focus = ref<HandFocus | null>(null)
  const loadingFocus = ref(false)
  /** 关注项在病人栏顶部折叠（默认收起）；综述走头部抽屉+确认交班弹窗 */
  const focusOpen = ref(false)

  const focusWindowText = computed(() => {
    if (!focus.value) return ''
    const start = formatDateTime(focus.value.windowStart)
    const end = formatDateTime(focus.value.windowEnd)
    return `${start} — ${end}`
  })

  const focusGeneratedText = computed(() => {
    if (!focus.value?.generatedAt) return ''
    const at = formatDateTime(focus.value.generatedAt)
    return focus.value.generatedBy ? `${at} · ${focus.value.generatedBy}` : at
  })

  function focusLevelColor(level: string): string {
    if (level === 'ERROR') return 'var(--color-error)'
    if (level === 'WARN') return 'var(--color-warning)'
    return 'var(--color-info)'
  }

  /** 点击关注项：按诊疗号选中本病区病人 */
  function pickFocusPatient(item: HandFocusItem) {
    if (!deps.detail.value || !item.cureNo) return
    const hit = deps.detail.value.patients.find((p) => p.cureNo === item.cureNo)
    if (hit) deps.selectedPatientId.value = hit.id
  }

  async function loadFocus(id: number) {
    loadingFocus.value = true
    try {
      focus.value = await getHandFocus(id)
    } catch (e) {
      focus.value = null
      message.error(e instanceof ApiError ? e.message : '加载系统关注项失败')
    } finally {
      loadingFocus.value = false
    }
  }

  async function onRefreshFocus() {
    if (!deps.detail.value || deps.detail.value.shift.status !== 'DRAFT') return
    loadingFocus.value = true
    try {
      focus.value = await refreshHandFocus(deps.detail.value.shift.id)
      message.success('系统关注项已重新汇总')
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : '汇总失败')
    } finally {
      loadingFocus.value = false
    }
  }

  return {
    focus,
    loadingFocus,
    focusOpen,
    focusWindowText,
    focusGeneratedText,
    focusLevelColor,
    pickFocusPatient,
    loadFocus,
    onRefreshFocus,
  }
}
