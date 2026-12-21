/**
 * 护理新消息专用通知音（PC）。
 * 与精灵按压/释放音分离；精灵不再播 notice。
 * 短时多条通知只响一次，避免连响。
 */
import noticeUrl from '../assets/sounds/notice.wav?url'

let ctx: AudioContext | null = null
let buffer: AudioBuffer | null = null
let warming: Promise<void> | null = null
let lastPlayAt = 0

/** 默认增益，约等于原精灵音量档 3/10 */
const NOTICE_VOLUME = 0.3
/** 冷却：窗口内再次 play 直接跳过（首条立刻响） */
const NOTICE_COOLDOWN_MS = 2500

function getCtx(): AudioContext {
  if (!ctx) ctx = new AudioContext()
  return ctx
}

async function ensureBuffer(): Promise<AudioBuffer> {
  if (buffer) return buffer
  const res = await fetch(noticeUrl)
  const arr = await res.arrayBuffer()
  buffer = await getCtx().decodeAudioData(arr.slice(0))
  return buffer
}

/** 用户手势后预热，降低首条通知被浏览器拦截的概率 */
export function warmNoticeSound(): void {
  if (warming) return
  warming = (async () => {
    try {
      const audio = getCtx()
      if (audio.state === 'suspended') await audio.resume()
      await ensureBuffer()
    } catch {
      /* optional */
    }
  })()
}

export async function playNursingNoticeSound(volume = NOTICE_VOLUME): Promise<void> {
  const now = Date.now()
  if (now - lastPlayAt < NOTICE_COOLDOWN_MS) return
  lastPlayAt = now
  try {
    const audio = getCtx()
    if (audio.state === 'suspended') await audio.resume()
    const buf = await ensureBuffer()
    const src = audio.createBufferSource()
    const gain = audio.createGain()
    src.buffer = buf
    gain.gain.value = Math.max(0, Math.min(1, volume))
    src.connect(gain)
    gain.connect(audio.destination)
    src.start(0)
  } catch {
    /* ignore autoplay / decode */
  }
}
