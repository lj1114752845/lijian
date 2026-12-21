export type AnchorH = 'left' | 'right' | null
export type AnchorV = 'top' | 'bottom' | null

/** 宿主控制的气泡页 */
export type BubblePage = {
  id?: string
  /** 纯文案；与 html 二选一，优先 html */
  label?: string
  body?: string
  html?: string
}

export type OpenBubbleOptions = {
  /** 覆盖默认展示时长（ms）；传 0 表示不自动关 */
  durationMs?: number
  /** 从哪一页打开；默认 0 */
  pageIndex?: number
  /** 无视 bubbleOn，强制打开（一般不用） */
  force?: boolean
}

/** 大小档位 1–9；档位 1 = 75px，每升一档 ×1.2，默认 6 */
export const SCALE_LEVEL_MIN = 1
export const SCALE_LEVEL_MAX = 9
export const SCALE_LEVEL_DEFAULT = 6
/** 气泡视觉下限对应档位（角色更小时气泡仍按此档尺寸） */
export const BUBBLE_MIN_SCALE_LEVEL = 5
export const SCALE_BASE_PX = 75
export const SCALE_STEP = 1.2

export function sizePxFromLevel(level: number): number {
  const n = Math.min(SCALE_LEVEL_MAX, Math.max(SCALE_LEVEL_MIN, Math.round(level)))
  return SCALE_BASE_PX * Math.pow(SCALE_STEP, n - 1)
}

/** 音量档位 1–10，默认 2；播放增益 = 档位 / 10 */
export const VOLUME_LEVEL_MIN = 1
export const VOLUME_LEVEL_MAX = 10
export const VOLUME_LEVEL_DEFAULT = 2

export function volumeFromLevel(level: number): number {
  const n = Math.min(VOLUME_LEVEL_MAX, Math.max(VOLUME_LEVEL_MIN, Math.round(level)))
  return n / VOLUME_LEVEL_MAX
}

export type WhaleSettings = {
  /** 大小档位 1–9，默认 6（75×1.2^(n-1)） */
  scaleLevel: number
  /** 音量档位 1–10，默认 2 */
  volumeLevel: number
  /** 按压音效 */
  pressSoundOn: boolean
  /** 气泡总开关；关闭后点击/通知都不弹气泡 */
  bubbleOn: boolean
  /** 隐藏精灵（不渲染可见，宿主可再启用） */
  hidden: boolean
  hideMenuBtn: boolean
  left: number | null
  top: number | null
  h: AnchorH
  v: AnchorV
  hOff: number
  vOff: number
  flip: boolean
}

export type CharacterClickPayload = { pageIndex: number; bubbleOpen: boolean }

/**
 * 点击角色回调：
 * - 返回 true：宿主已处理，库不再走内置安慰语
 * - 返回 false / void：走库内置精选话语
 */
export type CharacterClickHandler = (payload: CharacterClickPayload) => boolean | void

export type WhaleEvents = {
  characterClick: CharacterClickPayload
  bubbleClick: { pageIndex: number; page: BubblePage }
  pageChange: { pageIndex: number; page: BubblePage }
  bubbleOpen: { pageIndex: number }
  bubbleClose: Record<string, never>
  dragEnd: { left: number; top: number; flip: boolean }
  settingsChange: Partial<WhaleSettings>
}

export type WhaleEventHandlers = {
  characterClick?: CharacterClickHandler
  bubbleClick?: (payload: WhaleEvents['bubbleClick']) => void
  pageChange?: (payload: WhaleEvents['pageChange']) => void
  bubbleOpen?: (payload: WhaleEvents['bubbleOpen']) => void
  bubbleClose?: (payload: WhaleEvents['bubbleClose']) => void
  dragEnd?: (payload: WhaleEvents['dragEnd']) => void
  settingsChange?: (payload: WhaleEvents['settingsChange']) => void
}

export type MountWhaleOptions = {
  pages?: BubblePage[]
  /** 点击角色时的安慰语列表（可配置）；默认内置 20 句 */
  clickMessages?: string[]
  /** 默认 3000 */
  bubbleDurationMs?: number
  /** 大小档位 1–9，默认 6 */
  scaleLevel?: number
  /** 音量档位 1–10，默认 2 */
  volumeLevel?: number
  pressSoundOn?: boolean
  /** 默认 true */
  bubbleOn?: boolean
  /** 默认 false */
  hidden?: boolean
  hideMenuBtn?: boolean
  h?: AnchorH
  v?: AnchorV
  left?: number | null
  top?: number | null
  flip?: boolean
  on?: WhaleEventHandlers
}

export type WhaleHandle = {
  setPages(pages: BubblePage[]): void
  /** 覆盖点击安慰语 */
  setClickMessages(messages: string[]): void
  openBubble(opts?: OpenBubbleOptions): void
  closeBubble(): void
  goToPage(index: number): void
  setSettings(patch: Partial<WhaleSettings>): void
  destroy(): void
}

export const DEFAULT_BUBBLE_DURATION_MS = 3000
