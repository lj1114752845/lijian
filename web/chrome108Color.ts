/** Chrome 108 友好色值：rgb 通道 + hex 混合（替代 color-mix）。 */

export function parseHex(hex: string): [number, number, number] {
  let h = hex.trim().replace(/^#/, '')
  if (h.length === 3) h = h.split('').map((c) => c + c).join('')
  if (h.length !== 6) throw new Error(`invalid hex: ${hex}`)
  return [parseInt(h.slice(0, 2), 16), parseInt(h.slice(2, 4), 16), parseInt(h.slice(4, 6), 16)]
}

/** `24, 168, 232` — 供 `rgba(var(--x-rgb), 0.12)` */
export function hexToRgbChannels(hex: string): string {
  return parseHex(hex).join(', ')
}

/** color-mix(in srgb, a p%, b) ≈ a*p + b*(1-p)，p∈[0,1] */
export function mixHex(a: string, b: string, amountA: number): string {
  const [ar, ag, ab] = parseHex(a)
  const [br, bg, bb] = parseHex(b)
  const t = amountA
  const u = 1 - t
  const hex = (n: number) => Math.round(n).toString(16).padStart(2, '0')
  return `#${hex(ar * t + br * u)}${hex(ag * t + bg * u)}${hex(ab * t + bb * u)}`
}

export type MixSpec =
  | { left: string; pct: number; right: 'transparent' } // → only needs -rgb
  | { left: string; pct: number; right: string } // right is css var name without -- or 'white'

/** 宿主主题在 tokens() 末尾展开：rgb 通道 + 常用实色混合 token */
export function withChrome108ColorVars(
  vars: Record<string, string>,
  mixes: MixSpec[],
): Record<string, string> {
  const out: Record<string, string> = { ...vars }
  for (const [k, v] of Object.entries(vars)) {
    if (typeof v === 'string' && /^#[0-9a-fA-F]{3,8}$/.test(v)) {
      out[`${k}-rgb`] = hexToRgbChannels(v)
    }
  }
  // 固定错误红（组件里写死 #d03050）
  out['--hex-d03050-rgb'] = hexToRgbChannels('#d03050')
  out['--hex-f59e0b-rgb'] = hexToRgbChannels('#f59e0b')
  out['--hex-ffffff-rgb'] = '255, 255, 255'

  for (const { left, pct, right } of mixes) {
    const leftHex = vars[`--${left}`]
    if (!leftHex || !/^#/.test(leftHex)) continue
    if (right === 'transparent') continue
    const rightHex =
      right === 'white' ? '#ffffff' : right.startsWith('hex') ? `#${right.slice(3)}` : vars[`--${right}`]
    if (!rightHex || !/^#/.test(rightHex)) continue
    out[`--mix-${left}-${pct}-${right}`] = mixHex(leftHex, rightHex, pct / 100)
  }

  // #d03050 / #f59e0b / #c92a2a 与 surface/border 的混合
  const surface = vars['--color-surface']
  const border = vars['--color-border']
  if (surface?.startsWith('#')) {
    out['--mix-hexd03050-12-color-surface'] = mixHex('#d03050', surface, 0.12)
    out['--mix-hexf59e0b-14-color-surface'] = mixHex('#f59e0b', surface, 0.14)
    out['--mix-hexc92a2a-14-color-surface'] = mixHex('#c92a2a', surface, 0.14)
  }
  if (border?.startsWith('#')) {
    out['--mix-hexd03050-35-color-border'] = mixHex('#d03050', border, 0.35)
    out['--mix-hexc92a2a-42-color-border'] = mixHex('#c92a2a', border, 0.42)
  }
  return out
}

/** nursing / nurqctl / nursys-plat 共用混合清单 */
export const HOST_COLOR_MIXES: MixSpec[] = [
  { left: 'color-primary', pct: 6, right: 'color-surface' },
  { left: 'color-primary', pct: 8, right: 'color-surface' },
  { left: 'color-primary', pct: 10, right: 'color-surface' },
  { left: 'color-primary', pct: 12, right: 'color-surface' },
  { left: 'color-primary', pct: 14, right: 'color-surface' },
  { left: 'color-primary', pct: 12, right: 'color-border' },
  { left: 'color-primary', pct: 14, right: 'color-border' },
  { left: 'color-primary', pct: 22, right: 'color-border' },
  { left: 'color-primary', pct: 35, right: 'color-border' },
  { left: 'color-primary', pct: 36, right: 'color-border' },
  { left: 'color-primary', pct: 45, right: 'color-border' },
  { left: 'color-primary', pct: 12, right: 'white' },
  { left: 'color-primary', pct: 16, right: 'white' },
  { left: 'color-primary-pressed', pct: 12, right: 'color-surface' },
  { left: 'color-primary-pressed', pct: 40, right: 'color-border' },
  { left: 'color-error', pct: 12, right: 'color-surface' },
  { left: 'color-error', pct: 40, right: 'color-border' },
  { left: 'color-success', pct: 12, right: 'color-surface' },
  { left: 'color-success', pct: 40, right: 'color-border' },
  { left: 'color-warning', pct: 12, right: 'color-surface' },
  { left: 'color-warning', pct: 40, right: 'color-border' },
  { left: 'color-info', pct: 12, right: 'color-surface' },
  { left: 'color-info', pct: 40, right: 'color-border' },
  { left: 'color-text', pct: 4, right: 'color-surface' },
  { left: 'color-text', pct: 6, right: 'color-surface' },
  { left: 'color-text', pct: 8, right: 'color-surface' },
  { left: 'color-text', pct: 10, right: 'color-surface' },
  { left: 'color-text-muted', pct: 10, right: 'color-surface' },
  { left: 'color-text-secondary', pct: 8, right: 'color-surface' },
  { left: 'color-text-secondary', pct: 10, right: 'color-surface' },
  { left: 'color-page', pct: 72, right: 'color-surface' },
  { left: 'brand', pct: 6, right: 'color-surface' },
  { left: 'brand', pct: 12, right: 'color-surface' },
  { left: 'brand', pct: 45, right: 'color-border' },
  { left: 'brand', pct: 45, right: 'white' },
  { left: 'brand', pct: 50, right: 'white' },
  { left: 'age-color', pct: 14, right: 'color-surface' },
  { left: 'age-color', pct: 42, right: 'color-border' },
]
