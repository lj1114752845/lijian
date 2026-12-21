/** 对齐原版 SNAP_DEFAULTS v3：比例吸附 左右 10%、下 15%、上 0（关）、翻转线 50% */
export type SnapMode = 'ratio' | 'px' | 'off'

export type SnapConfig = {
  mode: SnapMode
  ratio: { L: number; T: number; R: number; B: number; F: number }
  px: { L: number; T: number; R: number; B: number; F: number }
}

export const SNAP_DEFAULTS: SnapConfig = {
  mode: 'ratio',
  ratio: { L: 10, T: 0, R: 10, B: 15, F: 50 },
  px: { L: 80, T: 0, R: 80, B: 80, F: -1 },
}

export type SnapBounds = { L: number; T: number; R: number; B: number; F: number }
export type SnapZones = {
  zH: 'left' | 'right' | null
  zV: 'top' | 'bottom' | null
  flip: boolean
}

export function snapBounds(vp: { w: number; h: number }, cfg: SnapConfig = SNAP_DEFAULTS): SnapBounds {
  const b: SnapBounds = { L: 0, T: 0, R: vp.w, B: vp.h, F: vp.w / 2 }
  if (!cfg || cfg.mode === 'off') return b
  if (cfg.mode === 'px') {
    b.L = cfg.px.L
    b.T = cfg.px.T
    b.R = vp.w - cfg.px.R
    b.B = vp.h - cfg.px.B
    b.F = cfg.px.F >= 0 ? cfg.px.F : vp.w / 2
  } else {
    b.L = (vp.w * cfg.ratio.L) / 100
    b.T = (vp.h * cfg.ratio.T) / 100
    b.R = (vp.w * (100 - cfg.ratio.R)) / 100
    b.B = (vp.h * (100 - cfg.ratio.B)) / 100
    b.F = (vp.w * cfg.ratio.F) / 100
  }
  return b
}

/** 图像占挂件盒右下 59.45%；翻转后视觉中心到左侧 */
export function artCenterAt(
  left: number,
  top: number,
  w: number,
  h: number,
  flipped: boolean,
): { cx: number; cy: number } {
  const iw = Math.max(1, w * 0.5945)
  const cx = flipped ? left + iw / 2 : left + w - iw / 2
  const cy = top + h - iw / 2
  return { cx, cy }
}

export function snapZones(
  cx: number,
  cyBox: number,
  cyImg: number,
  vp: { w: number; h: number },
  cfg: SnapConfig = SNAP_DEFAULTS,
): SnapZones {
  const out: SnapZones = { zH: null, zV: null, flip: false }
  if (!cfg || cfg.mode === 'off') return out
  const b = snapBounds(vp, cfg)
  out.flip = cx < b.F
  if (cx < b.L) out.zH = 'left'
  else if (cx > b.R) out.zH = 'right'
  if (cyBox < b.T) out.zV = 'top'
  else if (cyImg > b.B) out.zV = 'bottom'
  return out
}

export function clamp(n: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, n))
}
