import { ref } from 'vue'

const STORAGE_KEY = 'nursing.pixie.settings.v3'

export type PixiePrefs = {
  scaleLevel: number
  volumeLevel: number
  bubbleOn: boolean
  /** true：不显示精灵；默认隐藏，由顶栏「启用精灵」开启 */
  hidden: boolean
}

const DEFAULTS: PixiePrefs = {
  scaleLevel: 6,
  volumeLevel: 2,
  bubbleOn: true,
  hidden: true,
}

function read(): PixiePrefs {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (raw) {
      const parsed = JSON.parse(raw) as Partial<PixiePrefs>
      return {
        scaleLevel: parsed.scaleLevel ?? DEFAULTS.scaleLevel,
        volumeLevel: parsed.volumeLevel ?? DEFAULTS.volumeLevel,
        bubbleOn: parsed.bubbleOn ?? DEFAULTS.bubbleOn,
        hidden: parsed.hidden ?? DEFAULTS.hidden,
      }
    }
  } catch {
    /* ignore */
  }
  return { ...DEFAULTS }
}

function write(next: PixiePrefs) {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(next))
  } catch {
    /* ignore */
  }
}

/** 护理端精灵偏好（含隐藏）；顶栏「启用精灵」与挂件设置共用 */
export const pixiePrefs = ref<PixiePrefs>(read())

export function patchPixiePrefs(patch: Partial<PixiePrefs>) {
  pixiePrefs.value = { ...pixiePrefs.value, ...patch }
  write(pixiePrefs.value)
}

export function enablePixie() {
  patchPixiePrefs({ hidden: false })
}
