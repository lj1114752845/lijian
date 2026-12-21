import { request } from './http'

export type AsrFieldType = 'number' | 'text'

export interface AsrFieldRequest {
  key: string
  type: AsrFieldType
  min?: number | null
  max?: number | null
}

export interface AsrResult {
  text: string
  values: Record<string, number | string | null>
  outOfRange: string[]
  missing: string[]
  costMs: number
  audioMs: number
}

/** 上传 WAV 并按 key 抽取数值/文本；音频只在内存中，不落盘。 */
export function transcribeAsr(
  fields: AsrFieldRequest[],
  audio: Blob,
): Promise<AsrResult> {
  const form = new FormData()
  form.append('audio', audio, 'voice.wav')
  form.append('fields', JSON.stringify(fields))
  return request<AsrResult>('/asr/transcribe', {
    method: 'POST',
    body: form,
  })
}
