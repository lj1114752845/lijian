import { describe, expect, it } from 'vitest'
import { clonePlainCeDocument } from '../src/ce/cloneDocument'

describe('clonePlainCeDocument', () => {
  it('returns plain JSON without proxy traps', () => {
    const src = { main: [{ value: 't', nested: { a: 1 } }] }
    const out = clonePlainCeDocument(src) as { main: unknown[] }
    expect(out).toEqual(src)
    expect(out).not.toBe(src)
    expect(out.main[0]).not.toBe(src.main[0])
  })

  it('defaults empty document', () => {
    expect(clonePlainCeDocument(null)).toEqual({ main: [] })
  })
})
