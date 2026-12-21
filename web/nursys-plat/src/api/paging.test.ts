import { describe, expect, it } from 'vitest'
import { appendPageParams } from './paging'

describe('appendPageParams', () => {
  it('writes page and pageSize from object', () => {
    const q = new URLSearchParams()
    appendPageParams(q, { page: 2, pageSize: 50 })
    expect(q.get('page')).toBe('2')
    expect(q.get('pageSize')).toBe('50')
  })

  it('skips undefined fields', () => {
    const q = new URLSearchParams()
    appendPageParams(q, { page: 1 })
    expect(q.get('page')).toBe('1')
    expect(q.get('pageSize')).toBeNull()
  })
})
