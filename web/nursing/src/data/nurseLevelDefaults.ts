/** 元数据 NURSE_LEVEL.reserved1 为空时的默认背景 / 字色（与床卡种子一致） */
export const NURSE_LEVEL_DEFAULT_BG: Record<string, string> = {
  SPECIAL: '#F5BCBC',
  I: '#F7D0D0',
  II: '#F5E0B8',
  III: '#D4EBDA',
}

export const NURSE_LEVEL_DEFAULT_FG: Record<string, string> = {
  SPECIAL: '#9B1C1C',
  I: '#8B2A2A',
  II: '#7A4A12',
  III: '#2F5F3A',
}

const CANONICAL = new Set(['SPECIAL', 'I', 'II', 'III'])

/**
 * 只认现行码 SPECIAL|I|II|III。HIS 杂码须在 his-adapter 入站转换，前端不再猜。
 */
export function normalizeNurseLevelCode(raw: string | null | undefined): string | null {
  const s = (raw ?? '').trim().toUpperCase()
  if (!s) return null
  return CANONICAL.has(s) ? s : null
}

/** 按亮度选前景字色 */
export function contrastOnBg(bg: string): string {
  const hex = bg.replace('#', '')
  const full =
    hex.length === 3
      ? hex
          .split('')
          .map((c) => c + c)
          .join('')
      : hex
  if (full.length !== 6) return '#1f2937'
  const n = Number.parseInt(full, 16)
  if (Number.isNaN(n)) return '#1f2937'
  const r = (n >> 16) & 0xff
  const g = (n >> 8) & 0xff
  const b = n & 0xff
  const lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255
  return lum > 0.55 ? '#1f2937' : '#ffffff'
}
