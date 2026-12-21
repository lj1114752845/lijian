import { onUnmounted, type MaybeRefOrGetter, toValue } from 'vue'
import { onRealtimeEvent, type RealtimeEvent, type RealtimeEventType } from '../api/realtime'

/**
 * 事件 wardCode 常为护理系统码，页面工作病区常为 HIS 码。须用别名集合比对，不能只全等。
 */
export function realtimeEventMatchesWard(
  eventWard: string | undefined | null,
  keys: Iterable<string> | undefined | null,
): boolean {
  if (keys == null) return true
  const set = new Set(
    [...keys].map((s) => s.trim().toUpperCase()).filter((s) => s.length > 0),
  )
  if (set.size === 0) return true
  const w = (eventWard ?? '').trim()
  if (!w) return true
  return set.has(w.toUpperCase())
}

function sameCureNo(e: RealtimeEvent, cureNo?: string | null) {
  const c = (cureNo ?? '').trim()
  if (!c) return false
  if (e.cureNo && e.cureNo.toUpperCase() !== c.toUpperCase()) return false
  return true
}

const DEBOUNCE_MS = 300

/**
 * 300ms 防抖 + in-flight：飞行中若再触发则结束后补跑一次。
 * 自定义 SSE 处理器可复用，避免连发打爆列表接口。
 */
export function createDebouncedReload(load: () => void | Promise<void>, delayMs = DEBOUNCE_MS) {
  let debounceTimer: ReturnType<typeof setTimeout> | null = null
  let inFlight = false
  let pending = false

  const run = async () => {
    if (inFlight) {
      pending = true
      return
    }
    inFlight = true
    try {
      await load()
    } finally {
      inFlight = false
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
    }, delayMs)
  }

  const dispose = () => {
    if (debounceTimer != null) clearTimeout(debounceTimer)
    debounceTimer = null
    pending = false
  }

  return { schedule, dispose }
}

/**
 * SSE 到达时静默再拉当前页。医嘱/任务/检验/过敏等列表用，避免只刷新床卡侧栏。
 */
export function useRealtimeReload(
  load: () => void | Promise<void>,
  options: {
    types: RealtimeEventType[]
    cureNo?: MaybeRefOrGetter<string>
    /** 单个病区码；有 HIS/护理双码时请用 wardKeys */
    wardCode?: MaybeRefOrGetter<string>
    wardKeys?: MaybeRefOrGetter<Iterable<string>>
    ops?: string[]
  },
) {
  const typeSet = new Set(options.types)
  const opSet = options.ops?.map((x) => x.toUpperCase()) ?? null
  const { schedule, dispose } = createDebouncedReload(load)
  const stop = onRealtimeEvent((e) => {
    if (!typeSet.has(e.type)) return
    if (options.wardCode != null || options.wardKeys != null) {
      const keys = [
        ...(options.wardKeys != null ? [...toValue(options.wardKeys)] : []),
        ...(options.wardCode != null ? [toValue(options.wardCode)] : []),
      ]
      if (!realtimeEventMatchesWard(e.wardCode, keys)) return
    }
    if (options.cureNo != null && !sameCureNo(e, toValue(options.cureNo))) return
    if (opSet) {
      const op = (e.op ?? '').toUpperCase()
      if (!opSet.some((x) => op === x || op.includes(x))) return
    }
    schedule()
  })
  onUnmounted(() => {
    dispose()
    stop()
  })
}
