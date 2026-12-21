import { onUnmounted, ref } from 'vue'
import workletUrl from './wavRecorderProcessor.js?url'

type AudioContextCtor = new (options?: AudioContextOptions) => AudioContext

const TARGET_SAMPLE_RATE = 16000

function audioContextCtor(): AudioContextCtor | null {
  if (typeof window === 'undefined') return null
  const legacy = (window as unknown as { webkitAudioContext?: AudioContextCtor }).webkitAudioContext
  return window.AudioContext ?? legacy ?? null
}

function detectSupport(): boolean {
  if (typeof window === 'undefined' || !window.isSecureContext) return false
  if (!navigator.mediaDevices?.getUserMedia) return false
  if (!audioContextCtor()) return false
  return typeof AudioWorkletNode !== 'undefined'
}

/** 供按钮态与提示使用；实际录音仍需 start() 校验。 */
export function isWavRecorderSupported(): boolean {
  return detectSupport()
}

function mergeChunks(chunks: Float32Array[]): Float32Array {
  const length = chunks.reduce((sum, chunk) => sum + chunk.length, 0)
  const out = new Float32Array(length)
  let offset = 0
  for (const chunk of chunks) {
    out.set(chunk, offset)
    offset += chunk.length
  }
  return out
}

export function encodeWav(samples: Float32Array, sampleRate: number): Blob {
  const bytes = 44 + samples.length * 2
  const buffer = new ArrayBuffer(bytes)
  const view = new DataView(buffer)
  const writeText = (offset: number, text: string) => {
    for (let i = 0; i < text.length; i += 1) {
      view.setUint8(offset + i, text.charCodeAt(i))
    }
  }
  writeText(0, 'RIFF')
  view.setUint32(4, 36 + samples.length * 2, true)
  writeText(8, 'WAVE')
  writeText(12, 'fmt ')
  view.setUint32(16, 16, true)
  view.setUint16(20, 1, true)
  view.setUint16(22, 1, true)
  view.setUint32(24, sampleRate, true)
  view.setUint32(28, sampleRate * 2, true)
  view.setUint16(32, 2, true)
  view.setUint16(34, 16, true)
  writeText(36, 'data')
  view.setUint32(40, samples.length * 2, true)
  let offset = 44
  for (const sample of samples) {
    const clamped = Math.max(-1, Math.min(1, sample))
    view.setInt16(offset, clamped < 0 ? clamped * 0x8000 : clamped * 0x7fff, true)
    offset += 2
  }
  return new Blob([buffer], { type: 'audio/wav' })
}

export interface WavRecorderOptions {
  maxDurationMs?: number
  minDurationMs?: number
  onMaxDuration?: () => void
}

export function useWavRecorder(options: WavRecorderOptions = {}) {
  const supported = ref(detectSupport())
  const recording = ref(false)
  const elapsedMs = ref(0)
  const maxDurationMs = options.maxDurationMs ?? 60_000
  const minDurationMs = options.minDurationMs ?? 500

  let stream: MediaStream | null = null
  let ctx: AudioContext | null = null
  let source: MediaStreamAudioSourceNode | null = null
  let node: AudioWorkletNode | null = null
  let sink: GainNode | null = null
  let chunks: Float32Array[] = []
  let startedAt = 0
  let timer: number | null = null
  let maxTimer: number | null = null
  let starting = false

  function clearTimers() {
    if (timer != null) {
      window.clearInterval(timer)
      timer = null
    }
    if (maxTimer != null) {
      window.clearTimeout(maxTimer)
      maxTimer = null
    }
  }

  function cleanupGraph() {
    try {
      node?.port.close()
    } catch {
      // 已关闭时忽略
    }
    try {
      node?.disconnect()
    } catch {
      // 已断开时忽略
    }
    try {
      source?.disconnect()
    } catch {
      // 已断开时忽略
    }
    try {
      sink?.disconnect()
    } catch {
      // 已断开时忽略
    }
    stream?.getTracks().forEach((track) => track.stop())
    if (ctx) void ctx.close().catch(() => undefined)
    stream = null
    ctx = null
    source = null
    node = null
    sink = null
  }

  async function start() {
    if (recording.value || starting) return
    if (!supported.value) {
      throw new Error('当前访问方式不支持录音，请使用 HTTPS 或 localhost')
    }
    starting = true
    chunks = []
    elapsedMs.value = 0
    try {
      stream = await navigator.mediaDevices.getUserMedia({
        audio: {
          channelCount: 1,
          echoCancellation: true,
          noiseSuppression: true,
          autoGainControl: true,
        },
      })
      const Ctor = audioContextCtor()
      if (!Ctor) throw new Error('当前浏览器不支持音频采集')
      try {
        ctx = new Ctor({ sampleRate: TARGET_SAMPLE_RATE })
      } catch {
        ctx = new Ctor()
      }
      if (ctx.state === 'suspended') await ctx.resume()
      await ctx.audioWorklet.addModule(workletUrl)
      source = ctx.createMediaStreamSource(stream)
      node = new AudioWorkletNode(ctx, 'wav-recorder-processor', {
        numberOfInputs: 1,
        numberOfOutputs: 1,
        outputChannelCount: [1],
      })
      sink = ctx.createGain()
      sink.gain.value = 0
      node.port.onmessage = (event: MessageEvent<Float32Array>) => {
        if (event.data instanceof Float32Array) chunks.push(event.data)
      }
      source.connect(node)
      node.connect(sink)
      sink.connect(ctx.destination)
      startedAt = performance.now()
      recording.value = true
      timer = window.setInterval(() => {
        elapsedMs.value = Math.min(maxDurationMs, performance.now() - startedAt)
      }, 100)
      maxTimer = window.setTimeout(() => options.onMaxDuration?.(), maxDurationMs)
    } catch (error) {
      cleanupGraph()
      recording.value = false
      throw error
    } finally {
      starting = false
    }
  }

  async function stop(): Promise<Blob | null> {
    if (!recording.value) return null
    recording.value = false
    clearTimers()
    const durationMs = Math.min(maxDurationMs, performance.now() - startedAt)
    const sampleRate = ctx?.sampleRate ?? TARGET_SAMPLE_RATE
    const captured = chunks
    chunks = []
    cleanupGraph()
    elapsedMs.value = durationMs
    if (durationMs < minDurationMs) return null
    const samples = mergeChunks(captured)
    if (!samples.length) return null
    return encodeWav(samples, sampleRate)
  }

  function cancel() {
    recording.value = false
    clearTimers()
    chunks = []
    cleanupGraph()
    elapsedMs.value = 0
  }

  onUnmounted(cancel)

  return {
    supported,
    recording,
    elapsedMs,
    maxDurationMs,
    start,
    stop,
    cancel,
  }
}
