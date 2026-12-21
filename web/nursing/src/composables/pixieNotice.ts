/**
 * 护理主壳 Pixie 气泡通知总线。
 * MainLayout 挂载后生效；未挂载时推送 no-op（原 naive 通知仍走 useRealtimeBridge）。
 */
export type PixieNoticeHandler = (text: string) => void

let handler: PixieNoticeHandler | null = null

export function setPixieNoticeHandler(next: PixieNoticeHandler | null): void {
  handler = next
}

export function pushPixieNotice(text: string): void {
  const t = text.trim()
  if (!t || !handler) return
  handler(t)
}
