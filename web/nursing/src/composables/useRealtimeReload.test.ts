import { describe, expect, it } from 'vitest'
import { realtimeEventMatchesWard } from './useRealtimeReload'

describe('realtimeEventMatchesWard', () => {
  it('allows when no keys', () => {
    expect(realtimeEventMatchesWard('NK1W', null)).toBe(true)
    expect(realtimeEventMatchesWard('NK1W', undefined)).toBe(true)
  })

  it('matches HIS code against nursing+HIS aliases', () => {
    expect(realtimeEventMatchesWard('NK1W', ['NFK01', 'NK1W'])).toBe(true)
    expect(realtimeEventMatchesWard('NFK01', ['NFK01', 'NK1W'])).toBe(true)
  })

  it('rejects other wards', () => {
    expect(realtimeEventMatchesWard('WARD_B', ['NFK01', 'NK1W'])).toBe(false)
  })

  it('allows missing event ward', () => {
    expect(realtimeEventMatchesWard('', ['NFK01'])).toBe(true)
    expect(realtimeEventMatchesWard(null, ['NFK01'])).toBe(true)
  })
})
