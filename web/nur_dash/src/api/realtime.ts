import { request } from './http'

/** 大屏只关心通知事件；其余字段保持宽松，避免后端扩展时解析失败。 */
export interface ScreenRealtimeEvent {
  v?: number
  type?: string
  op?: string
  noticeId?: number
  title?: string
  scope?: string
  level?: string
  screenEnabled?: boolean
  wardCode?: string
  empNos?: string[]
}

const CONNECTION_ID_KEY = 'nur-dash.realtime.connectionId'
const RECONNECT_MS = 3000

function connectionId(): string {
  try {
    const existing = sessionStorage.getItem(CONNECTION_ID_KEY)?.trim()
    if (existing) return existing
    const id =
      typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
        ? crypto.randomUUID()
        : `dash-rt-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`
    sessionStorage.setItem(CONNECTION_ID_KEY, id)
    return id
  } catch {
    return `dash-rt-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`
  }
}

function parseSseChunk(buffer: string): { events: ScreenRealtimeEvent[]; rest: string } {
  const parts = buffer.split('\n\n')
  const rest = parts.pop() ?? ''
  const events: ScreenRealtimeEvent[] = []
  for (const block of parts) {
    let dataLine = ''
    for (const line of block.split('\n')) {
      if (line.startsWith('data:')) dataLine += line.slice(5).trim()
    }
    if (!dataLine) continue
    try {
      const parsed = JSON.parse(dataLine) as ScreenRealtimeEvent
      if (parsed?.type && parsed.type !== 'HEARTBEAT') events.push(parsed)
    } catch {
      // 忽略不完整/非法事件
    }
  }
  return { events, rest }
}

/**
 * 用 fetch + Cookie 订阅大屏 SSE。
 * EventSource 不能自定义 X-Client-Channel，因此必须走 fetch；
 * 断线 3s 重连，401 先走一次普通请求触发 refresh。
 */
export function connectScreenRealtime(options: {
  wardCode: string
  onEvent: (event: ScreenRealtimeEvent) => void
  onOpen?: () => void
}): () => void {
  const ward = (options.wardCode ?? '').trim()
  if (!ward) return () => {}

  const ac = new AbortController()
  let stopped = false
  let retryTimer: ReturnType<typeof setTimeout> | null = null
  let retryResolve: (() => void) | null = null
  let buffer = ''

  const stop = () => {
    stopped = true
    if (retryTimer != null) {
      clearTimeout(retryTimer)
      retryTimer = null
    }
    // 唤醒正在等待重连的 loop，避免 stop 后留下悬挂 Promise
    retryResolve?.()
    retryResolve = null
    ac.abort()
  }

  const loop = async () => {
    while (!stopped) {
      try {
        const res = await fetch(`/api/events/stream?wardCode=${encodeURIComponent(ward)}`, {
          method: 'GET',
          credentials: 'include',
          headers: {
            Accept: 'text/event-stream',
            'X-Client-Channel': 'DASH',
            'X-Realtime-Connection-Id': connectionId(),
          },
          signal: ac.signal,
        })
        if (res.status === 401) {
          // Cookie 过期：普通请求会走 refresh，成功后重连 SSE；失败则回登录页
          await request('/auth/me')
        }
        if (!res.ok || !res.body) throw new Error(`SSE ${res.status}`)

        options.onOpen?.()
        buffer = ''
        const reader = res.body.getReader()
        const decoder = new TextDecoder('utf-8')
        while (!stopped) {
          const { done, value } = await reader.read()
          if (done) break
          buffer += decoder.decode(value, { stream: true })
          const parsed = parseSseChunk(buffer)
          buffer = parsed.rest
          for (const event of parsed.events) options.onEvent(event)
        }
      } catch (e) {
        if (stopped || (e instanceof DOMException && e.name === 'AbortError')) return
      }
      if (stopped) return
      await new Promise<void>((resolve) => {
        retryResolve = resolve
        retryTimer = setTimeout(() => {
          retryTimer = null
          retryResolve = null
          resolve()
        }, RECONNECT_MS)
      })
    }
  }

  void loop()
  return stop
}
