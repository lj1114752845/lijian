import { describe, expect, it } from 'vitest'

import { detectDialect } from '../src/script/dialect'

describe('detectDialect', () => {
  it('recognizes SELECT and WITH as sql', () => {
    expect(detectDialect('SELECT 1 AS value')).toBe('sql')
    expect(detectDialect('WITH cte AS (SELECT 1 AS x) SELECT x AS value FROM cte')).toBe('sql')
  })

  it('strips leading comments before SELECT', () => {
    expect(detectDialect('-- note\nSELECT 1 AS value')).toBe('sql')
    expect(detectDialect('/* block */\nSELECT 1 AS value')).toBe('sql')
  })

  it('keeps prefixed dialects', () => {
    expect(detectDialect('JS: return 1')).toBe('js')
    expect(detectDialect('SerSQL: SELECT 1')).toBe('serSql')
  })

  it('defaults unknown to js', () => {
    expect(detectDialect('return { value: 1 }')).toBe('js')
  })
})
