import { beforeEach, describe, expect, it, vi } from 'vitest'
import { transcribeAsr } from './asr'

const mocks = vi.hoisted(() => ({
  request: vi.fn(),
}))

vi.mock('./http', () => ({ request: mocks.request }))

describe('transcribeAsr', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mocks.request.mockResolvedValue({
      text: '',
      values: {},
      outOfRange: [],
      missing: [],
      costMs: 0,
      audioMs: 0,
    })
  })

  it('以 multipart 提交 audio 与 fields，并走 /asr/transcribe', async () => {
    const audio = new Blob([new Uint8Array([1, 2, 3])], { type: 'audio/wav' })
    await transcribeAsr(
      [
        { key: '体温', type: 'number' },
        { key: '观察', type: 'text' },
      ],
      audio,
    )

    expect(mocks.request).toHaveBeenCalledTimes(1)
    const [path, init] = mocks.request.mock.calls[0] as [string, RequestInit]
    expect(path).toBe('/asr/transcribe')
    expect(init.method).toBe('POST')
    const form = init.body as FormData
    expect(form).toBeInstanceOf(FormData)
    const file = form.get('audio') as File
    expect(file.name).toBe('voice.wav')
    expect(file.type).toBe('audio/wav')
    expect(JSON.parse(String(form.get('fields')))).toEqual([
      { key: '体温', type: 'number' },
      { key: '观察', type: 'text' },
    ])
  })
})
