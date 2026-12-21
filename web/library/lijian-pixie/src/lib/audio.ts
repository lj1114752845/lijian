import pressUrl from '../../assets/press.mp3?url'
import releaseUrl from '../../assets/release.mp3?url'

let ctx: AudioContext | null = null
const cache = new Map<string, AudioBuffer>()

function getCtx(): AudioContext {
  if (!ctx) ctx = new AudioContext()
  return ctx
}

async function loadBuffer(url: string): Promise<AudioBuffer> {
  const hit = cache.get(url)
  if (hit) return hit
  const res = await fetch(url)
  const arr = await res.arrayBuffer()
  const buf = await getCtx().decodeAudioData(arr.slice(0))
  cache.set(url, buf)
  return buf
}

export async function warmSounds(): Promise<void> {
  try {
    await Promise.all([loadBuffer(pressUrl), loadBuffer(releaseUrl)])
  } catch {
    /* optional */
  }
}

export async function playSound(url: string, volume: number): Promise<void> {
  try {
    const audio = getCtx()
    if (audio.state === 'suspended') await audio.resume()
    const buf = await loadBuffer(url)
    const src = audio.createBufferSource()
    const gain = audio.createGain()
    src.buffer = buf
    gain.gain.value = Math.max(0, Math.min(1, volume))
    src.connect(gain)
    gain.connect(audio.destination)
    src.start(0)
  } catch {
    /* ignore */
  }
}

/** 仅按压/释放；通知音已迁至护理宿主 */
export const SOUND = {
  press: pressUrl,
  release: releaseUrl,
} as const
