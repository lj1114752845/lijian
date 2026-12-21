/**
 * 标签扫码载荷：纯 ASCII 用原文；含非 ASCII（如中文床号）时 URI 编码，
 * 保证 CODE128 可画，且二维码与一维码内容一致（扫后可用 decodeURIComponent 还原）。
 */
export function labelScanPayload(raw: string): string {
  const text = raw.trim()
  if (!text) return ''
  if (/^[\x00-\x7F]*$/.test(text)) return text
  return encodeURIComponent(text)
}
