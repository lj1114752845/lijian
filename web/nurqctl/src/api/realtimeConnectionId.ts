/** 本浏览器 tab 的 SSE 连接 id（sessionStorage，刷新页保留、新 tab 新 id）。 */
const STORAGE_KEY = 'lj.realtime.connectionId'

export const REALTIME_CONNECTION_HEADER = 'X-Realtime-Connection-Id'

export function getRealtimeConnectionId(): string {
  try {
    const existing = sessionStorage.getItem(STORAGE_KEY)?.trim()
    if (existing) return existing
    const id =
      typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
        ? crypto.randomUUID()
        : `rt-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`
    sessionStorage.setItem(STORAGE_KEY, id)
    return id
  } catch {
    return `rt-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`
  }
}
