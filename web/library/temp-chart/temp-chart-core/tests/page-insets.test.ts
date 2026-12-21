import { describe, expect, it } from 'vitest'
import { LAYOUT, GRID_WIDTH } from '../src/constant'
import {
  createSheetGeometry,
  pageWidthOf,
  resolvePageInsets,
} from '../src/geometry'

describe('page insets', () => {
  it('defaults to LAYOUT.padding when unset', () => {
    expect(resolvePageInsets(null)).toEqual({
      top: LAYOUT.padding,
      right: LAYOUT.padding,
      bottom: LAYOUT.padding,
      left: LAYOUT.padding,
    })
  })

  it('uses paddingY / paddingX symmetrically', () => {
    const insets = resolvePageInsets({ paddingY: 8, paddingX: 30 })
    expect(insets).toEqual({ top: 8, right: 30, bottom: 8, left: 30 })
    const g = createSheetGeometry(insets)
    expect(g.padding).toBe(30)
    expect(g.gridX0).toBe(30 + LAYOUT.axisPulseWidth + LAYOUT.axisTempWidth)
    expect(g.pageWidth).toBe(30 + LAYOUT.axisPulseWidth + LAYOUT.axisTempWidth + GRID_WIDTH + 30)
    expect(g.pageWidth).toBe(pageWidthOf(insets))
  })

  it('ignores obsolete padding / paddingTop fields', () => {
    expect(
      resolvePageInsets({
        padding: 99,
        paddingTop: 1,
        paddingLeft: 2,
        paddingY: 10,
        paddingX: 20,
      }),
    ).toEqual({ top: 10, right: 20, bottom: 10, left: 20 })
  })

  it('default page width matches CE layout', () => {
    expect(pageWidthOf(resolvePageInsets(null))).toBeCloseTo(
      LAYOUT.padding * 2 + LAYOUT.axisPulseWidth + LAYOUT.axisTempWidth + GRID_WIDTH,
      5,
    )
  })
})
