import { describe, expect, it } from 'vitest'
import { COLORS } from '../src/constant'
import {
  parseRedHours,
  parseSlotColorMode,
  resolveTimeSlotColor,
} from '../src/timeSlotStyle'

describe('time slot color', () => {
  it('day-night: only 2/18/22 red by default', () => {
    expect(resolveTimeSlotColor(2, 'day-night')).toBe(COLORS.red)
    expect(resolveTimeSlotColor(18, 'day-night')).toBe(COLORS.red)
    expect(resolveTimeSlotColor(22, 'day-night')).toBe(COLORS.red)
    expect(resolveTimeSlotColor(6, 'day-night')).toBe(COLORS.text)
    expect(resolveTimeSlotColor(10, 'day-night')).toBe(COLORS.text)
    expect(resolveTimeSlotColor(14, 'day-night')).toBe(COLORS.text)
  })

  it('all-red: every hour red', () => {
    for (const h of [2, 6, 10, 14, 18, 22]) {
      expect(resolveTimeSlotColor(h, 'all-red')).toBe(COLORS.red)
    }
  })

  it('parses redHours and mode from props-like values', () => {
    expect(parseSlotColorMode('all-red')).toBe('all-red')
    expect(parseSlotColorMode('day-night')).toBe('day-night')
    expect(parseSlotColorMode(undefined)).toBe('day-night')
    expect(parseRedHours('2, 18，22')).toEqual([2, 18, 22])
    expect(resolveTimeSlotColor(6, 'day-night', parseRedHours('2,6,18,22'))).toBe(
      COLORS.red,
    )
  })
})
