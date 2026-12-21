import { ref, type Ref } from 'vue'

export type UiNoticeType = 'success' | 'error' | 'warning' | 'info'

export interface UiNotice {
  id: number
  type: UiNoticeType
  text: string
}

export interface UiNoticeSink {
  /** 最近一条提示；View 监听后调用 message/notification 展示 */
  notice: Ref<UiNotice | null>
  success: (text: string) => void
  error: (text: string) => void
  warning: (text: string) => void
  info: (text: string) => void
}

/** 业务 composable 只产出提示状态，不直接操作 naive-ui。 */
export function createUiNotice(): UiNoticeSink {
  const notice = ref<UiNotice | null>(null)
  let seq = 0
  const push = (type: UiNoticeType, text: string) => {
    notice.value = { id: ++seq, type, text: String(text) }
  }
  return {
    notice,
    success: (text) => push('success', text),
    error: (text) => push('error', text),
    warning: (text) => push('warning', text),
    info: (text) => push('info', text),
  }
}
