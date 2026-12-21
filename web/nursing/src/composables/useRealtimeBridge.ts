import { watch, type Ref, onUnmounted } from 'vue'
import {
  connectRealtimeStream,
  onRealtimeEvent,
  realtimeNoticeForMe,
  realtimeNoticeText,
  type RealtimeEvent,
} from '../api/realtime'
import type { AuthSession } from '../api/types'
import { playNursingNoticeSound, warmNoticeSound } from '../utils/noticeSound'
import { pushPixieNotice } from './pixieNotice'
import { createUiNotice } from '../utils/uiNotice'

const THROTTLE_MS = 2000

/**
 * 登录且选定工作病区后维持 SSE（数据刷新 + 院内通知同通道，按 type 分类）。
 * 业务页通过 onRealtimeEvent 订阅；右上角轻提示节流。
 */
export function useRealtimeBridge(
  wardCode: Ref<string>,
  session: Ref<AuthSession | null>,
) {
  const uiNotice = createUiNotice()
  let stopStream: (() => void) | null = null
  let lastNoticeKey = ''
  let lastNoticeAt = 0

  function restart() {
    stopStream?.()
    stopStream = null
    const ward = wardCode.value?.trim()
    const signedIn = !!session.value?.user
    if (!ward || !signedIn) return
    warmNoticeSound()
    stopStream = connectRealtimeStream({ wardCode: ward })
  }

  function maybeNotify(e: RealtimeEvent) {
    const me = (session.value?.user?.empNo ?? '').trim()
    // 院内通知：按受众过滤；铃铛另订 NOTICE_CHANGED 拉列表
    if (e.type === 'NOTICE_CHANGED') {
      if (!realtimeNoticeForMe(e, me, wardCode.value)) return
    }
    // 不良事件退回/结案：只提醒上报人本人，避免整病区刷屏
    if (e.type === 'ADVERSE_CHANGED') {
      const reporter = (e.reporterEmpNo ?? '').trim()
      if (reporter && me && reporter.toUpperCase() !== me.toUpperCase()) return
      const op = (e.op ?? '').toUpperCase()
      if (op === 'RESUBMITTED') return
    }
    // 检查整改指派：只提醒责任人（开查已走 NOTICE_CHANGED）
    if (e.type === 'CHECK_CHANGED') {
      const owner = (e.ownerEmpNo ?? '').trim()
      const op = (e.op ?? '').toUpperCase()
      if (op === 'START') return
      if (op === 'ASSIGN' && owner && me && owner.toUpperCase() !== me.toUpperCase()) return
      if (op === 'ISSUE_DONE') return
    }
    // 高危措施指派：只提醒责任人
    if (e.type === 'RISK_CHANGED') {
      const owner = (e.ownerEmpNo ?? '').trim()
      const op = (e.op ?? '').toUpperCase()
      if ((op === 'ASSIGN' || op === 'ENROLL') && owner && me && owner.toUpperCase() !== me.toUpperCase()) {
        return
      }
      if (op === 'MEASURE_DONE') return
    }
    const title = realtimeNoticeText(e)
    if (!title) return
    const key = `${e.type}:${(e.op ?? '').toUpperCase()}:${title}`
    const now = Date.now()
    if (key === lastNoticeKey && now - lastNoticeAt < THROTTLE_MS) return
    lastNoticeKey = key
    lastNoticeAt = now
    uiNotice.info(title)
    // 本人在其它端（App/另一 tab 已排除）引发：只提示不播音
    const actor = (e.actorEmpNo ?? '').trim().toUpperCase()
    const selfAction = !!me && !!actor && actor === me.toUpperCase()
    if (!selfAction) {
      void playNursingNoticeSound()
    }
    // 主壳 Pixie 仅气泡文案（未挂载时 no-op）；不播音
    pushPixieNotice(title)
  }

  watch([wardCode, () => session.value?.user?.id], () => restart(), { immediate: true })

  const stopListen = onRealtimeEvent(maybeNotify)

  onUnmounted(() => {
    stopListen()
    stopStream?.()
    stopStream = null
  })

  return {
    uiNotice,
    onEvent: onRealtimeEvent as (listener: (e: RealtimeEvent) => void) => () => void,
  }
}
