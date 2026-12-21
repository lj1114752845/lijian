import { watch, onUnmounted, type Ref } from 'vue'
import { createUiNotice } from '../utils/uiNotice'
import {
  connectRealtimeStreams,
  onRealtimeEvent,
  realtimeNoticeForMe,
  realtimeNoticeText,
  type RealtimeEvent,
  type RealtimeEventType,
} from '../api/realtime'
import type { AuthSession } from '../api/types'
import { listDeptLookups } from '../api/lookup'

const THROTTLE_MS = 2000

/**
 * 质控工作台 SSE：按数据范围病区订阅；业务页用 [useQcRealtimeReload] 刷新。
 */
export function useQcRealtimeBridge(session: Ref<AuthSession | null>) {
  const uiNotice = createUiNotice()
  let stopStream: (() => void) | null = null
  let lastNoticeKey = ''
  let lastNoticeAt = 0
  let wardCodes: string[] = []

  async function resolveWards(): Promise<string[]> {
    const user = session.value?.user
    if (!user) return []
    const scope = user.dataScope
    const fromScope = (scope?.wards ?? []).map((w) => String(w).trim()).filter(Boolean)
    if (fromScope.length > 0) return fromScope
    if (!scope?.all && !user.reserved) return []
    // 全院账号：拉启用病区列表（type=WARD）
    try {
      const depts = await listDeptLookups()
      return depts
        .filter((d) => (d.type || '').toUpperCase() === 'WARD')
        .map((d) => d.code.trim())
        .filter(Boolean)
    } catch {
      return []
    }
  }

  async function restart() {
    stopStream?.()
    stopStream = null
    const signedIn = !!session.value?.user
    if (!signedIn) {
      wardCodes = []
      return
    }
    wardCodes = await resolveWards()
    if (wardCodes.length === 0) return
    stopStream = connectRealtimeStreams({
      wardCodes,
      accessToken: session.value?.accessToken ?? null,
    })
  }

  function maybeNotify(e: RealtimeEvent) {
    const me = (session.value?.user?.empNo ?? '').trim()
    // 质控台不弹护理任务/病人/评估等提示，避免与护理端消息混用
    const qcToastTypes = new Set([
      'ADVERSE_CHANGED',
      'CHECK_CHANGED',
      'RISK_CHANGED',
      'KPI_CHANGED',
      'NOTICE_CHANGED',
    ])
    if (!qcToastTypes.has(e.type)) return
    if (e.type === 'NOTICE_CHANGED') {
      if (!realtimeNoticeForMe(e, me)) return
    }
    // 开查提示走 NOTICE_CHANGED，不在此弹 START
    if (e.type === 'CHECK_CHANGED' && (e.op ?? '').toUpperCase() === 'START') return
    const title = realtimeNoticeText(e)
    if (!title) return
    const key = `${e.type}:${(e.op ?? '').toUpperCase()}:${title}`
    const now = Date.now()
    if (key === lastNoticeKey && now - lastNoticeAt < THROTTLE_MS) return
    lastNoticeKey = key
    lastNoticeAt = now
    uiNotice.info(title)
  }

  watch(
    () => session.value?.user?.id,
    () => {
      void restart()
    },
    { immediate: true },
  )

  const stopListen = onRealtimeEvent(maybeNotify)

  onUnmounted(() => {
    stopListen()
    stopStream?.()
    stopStream = null
  })

  return { uiNotice }
}

const RELOAD_DEBOUNCE_MS = 300

/**
 * 页面在收到指定 SSE 类型时静默重拉；约 300ms 防抖 + in-flight；可选 match 过滤详情。
 */
export function useQcRealtimeReload(
  types: RealtimeEventType[],
  reload: () => void | Promise<void>,
  match?: (e: RealtimeEvent) => boolean,
) {
  const typeSet = new Set(types)
  let busy = false
  let pending = false
  let debounceTimer: ReturnType<typeof setTimeout> | null = null

  const run = async () => {
    if (busy) {
      pending = true
      return
    }
    busy = true
    try {
      await reload()
    } finally {
      busy = false
      if (pending) {
        pending = false
        schedule()
      }
    }
  }

  const schedule = () => {
    if (debounceTimer != null) clearTimeout(debounceTimer)
    debounceTimer = setTimeout(() => {
      debounceTimer = null
      void run()
    }, RELOAD_DEBOUNCE_MS)
  }

  const stop = onRealtimeEvent((e) => {
    if (!typeSet.has(e.type)) return
    if (match && !match(e)) return
    schedule()
  })
  onUnmounted(() => {
    if (debounceTimer != null) clearTimeout(debounceTimer)
    stop()
  })
}
