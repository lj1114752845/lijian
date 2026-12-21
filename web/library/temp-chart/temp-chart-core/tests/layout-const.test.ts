import { describe, expect, it } from 'vitest'
import {
  DAY_COUNT,
  TIME_SLOTS,
  TEMP_MAX,
  PULSE_MAX,
  LAYOUT,
  GRID_WIDTH,
} from '../src/constant'
import { pageWidthOf, resolvePageInsets } from '../src/geometry'

describe('CE layout constants', () => {
  it('matches CE day/slot grid', () => {
    expect(DAY_COUNT).toBe(7)
    expect(TIME_SLOTS).toEqual([2, 6, 10, 14, 18, 22])
    expect(TEMP_MAX).toBe(42)
    expect(PULSE_MAX).toBe(180)
  })

  it('matches CE cell size and default page width', () => {
    expect(LAYOUT.minorCellWidth).toBe(4.8)
    expect(LAYOUT.minorCellHeight).toBe(19)
    expect(GRID_WIDTH).toBeCloseTo(7 * 6 * 4 * 4.8, 5)
    expect(pageWidthOf(resolvePageInsets(null))).toBeCloseTo(
      16 * 2 + 40 + 38 + GRID_WIDTH,
      5,
    )
  })
})
