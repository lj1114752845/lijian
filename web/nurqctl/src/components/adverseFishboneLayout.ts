/** 鱼骨图布局与胶囊排版（纯计算，无 Vue 依赖） */

export const HEAD_HALF_H = 52
export const HEAD_TIP = 132
export const LINE_H = 14
/** 沿肋骨：靠尖端 / 靠主骨；T1 勿贴主骨 */
export const T0 = 0.12
export const T1 = 0.72
export const USABLE_RATIO = T1 - T0
export const MIN_GAP = 10
/** 左侧留白，避免胶囊贴边被裁 */
export const X_PAD = 56
/** 显示区固定高度；肋骨加长后整体缩放塞进此高度，不出现 +N */
export const VIEW_H = 380

export type CatView = {
  code: string
  name: string
  side: 'top' | 'bottom'
  color: string
}

export type Rib = {
  key: string
  label: string
  side: 'top' | 'bottom'
  color: string
  soft: string
  baseX: number
  tipX: number
  tipY: number
  items: string[]
  more: number
  total: number
}

export type CauseMark = {
  key: string
  idx: number
  full: string
  lines: string[]
  color: string
  soft: string
  ax: number
  ay: number
  bx: number
  by: number
  pillX: number
  pillY: number
  pillW: number
  pillH: number
  textX: number
  lineH: number
}

export type FishboneLayout = {
  width: number
  height: number
  spineY: number
  tipYTop: number
  tipYBottom: number
  lean: number
  firstBase: number
  headX: number
  tailX: number
}

export function truncate(text: string, max = 12): string {
  const t = text.trim()
  return t.length > max ? `${t.slice(0, max)}…` : t
}

function charW(ch: string): number {
  return /[\u4e00-\u9fff]/.test(ch) ? 12 : 7
}

function textWidth(text: string): number {
  let w = 0
  for (const ch of text) w += charW(ch)
  return w
}

/** 超长换行，最多两行；第三行起收成省略，避免胶囊横向顶到邻骨。 */
export function wrapCause(text: string): { lines: string[]; width: number } {
  const maxW = 84
  const raw = text.trim()
  const lines: string[] = []
  let cur = ''
  let w = 0
  let i = 0
  const chars = [...raw]
  while (i < chars.length && lines.length < 2) {
    const ch = chars[i]
    const cw = charW(ch)
    if (cur && w + cw > maxW) {
      lines.push(cur)
      cur = ''
      w = 0
      continue
    }
    cur += ch
    w += cw
    i++
  }
  if (lines.length < 2 && cur) {
    lines.push(cur)
    cur = ''
  }
  if (i < chars.length && lines.length > 0) {
    const last = lines[lines.length - 1]
    lines[lines.length - 1] = `${last.slice(0, Math.max(1, last.length - 1))}…`
  }
  const width = Math.min(Math.max(28, ...lines.map((l) => textWidth(l))) + 16, 100)
  return { lines: lines.filter(Boolean), width }
}

function pillHOf(text: string): number {
  return wrapCause(text).lines.length * LINE_H + 8
}

/** 均匀铺开所需的肋骨可用长度 */
function needUsableLen(items: string[]): number {
  if (items.length === 0) return 100
  if (items.length === 1) return 48
  let sum = 0
  for (const full of items) sum += pillHOf(full)
  return sum + MIN_GAP * (items.length - 1)
}

/**
 * 数据多则加长肋骨（抬高 viewBox）；
 * 显示高度固定，由 CSS 缩放塞进 VIEW_H，不截断、不 +N。
 * 肋骨朝鱼尾倾斜约 48°，避免近乎竖直。
 */
export function computeLayout(catViews: CatView[], bone: Record<string, string[]>): FishboneLayout {
  const top = catViews.filter((c) => c.side === 'top')
  const bottom = catViews.filter((c) => c.side === 'bottom')
  const topNeed = Math.max(0, ...top.map((c) => needUsableLen(bone[c.code] || [])))
  const bottomNeed = Math.max(0, ...bottom.map((c) => needUsableLen(bone[c.code] || [])))
  const needUsable = Math.max(topNeed, bottomNeed, 110)
  // tan(48°)≈1.11，水平后退 ≈ 竖直高度 / 1.11
  const slope = 1.11
  const lenFactor = Math.hypot(1 / slope, 1)
  const rise = Math.max(168, needUsable / (USABLE_RATIO * lenFactor))
  const lean = rise / slope
  const labelPad = 44
  const height = Math.round(Math.max((rise + labelPad) * 2, 420))
  const spineY = height / 2
  const x0 = X_PAD + lean
  const tailX = 36 + x0
  // 最左肋骨尖端朝鱼尾，留出主骨再接到尾巴
  const firstBase = tailX + lean + 160
  const lastRibX = firstBase + 520
  const headX = lastRibX + 110
  return {
    width: Math.round(headX + HEAD_TIP + 16),
    height,
    spineY,
    tipYTop: spineY - rise,
    tipYBottom: spineY + rise,
    lean,
    firstBase,
    headX,
    tailX,
  }
}

export function computeRibs(
  catViews: CatView[],
  bone: Record<string, string[]>,
  layout: FishboneLayout,
  softOf: (color: string) => string,
): Rib[] {
  const top = catViews.filter((c) => c.side === 'top')
  const bottom = catViews.filter((c) => c.side === 'bottom')
  const { tipYTop, tipYBottom, lean, firstBase } = layout
  const list: Rib[] = []
  const place = (cats: CatView[], side: 'top' | 'bottom') => {
    const n = Math.max(cats.length, 1)
    const span = side === 'top' ? 520 : 440
    const start = firstBase + (side === 'top' ? 0 : 48)
    const tipY = side === 'top' ? tipYTop : tipYBottom
    cats.forEach((cat, i) => {
      const u = n === 1 ? 0.5 : i / Math.max(n - 1, 1)
      const all = bone[cat.code] || []
      const baseX = start + u * span
      list.push({
        key: cat.code,
        label: cat.name,
        side,
        color: cat.color,
        soft: softOf(cat.color),
        baseX,
        tipX: baseX - lean,
        tipY,
        items: all,
        more: 0,
        total: all.length,
      })
    })
  }
  place(top, 'top')
  place(bottom, 'bottom')
  return list
}

export function computeCauseMarks(ribs: Rib[], spineY: number): CauseMark[] {
  const marks: CauseMark[] = []
  for (const rib of ribs) {
    const all = rib.items
    const n = all.length
    if (n === 0) continue
    const dx = rib.baseX - rib.tipX
    const dy = spineY - rib.tipY
    const len = Math.hypot(dx, dy) || 1
    const nx = -dy / len
    const ny = dx / len
    const towardTail = nx <= 0 ? 1 : -1
    const tick = 14
    all.forEach((full, idx) => {
      const wrapped = wrapCause(full)
      const pillH = wrapped.lines.length * LINE_H + 8
      const t = n === 1 ? (T0 + T1) / 2 : T0 + (idx / (n - 1)) * (T1 - T0)
      const ax = rib.tipX + dx * t
      const ay = rib.tipY + dy * t
      const bx = ax + nx * towardTail * tick
      const by = ay + ny * towardTail * tick
      const pillW = wrapped.width
      const pillX = bx - pillW - 4
      const pillY = by - pillH / 2
      marks.push({
        key: rib.key,
        idx,
        full,
        lines: wrapped.lines,
        color: rib.color,
        soft: rib.soft,
        ax,
        ay,
        bx,
        by,
        pillX,
        pillY,
        pillW,
        pillH,
        textX: pillX + pillW / 2,
        lineH: LINE_H,
      })
    })
  }
  return marks
}
