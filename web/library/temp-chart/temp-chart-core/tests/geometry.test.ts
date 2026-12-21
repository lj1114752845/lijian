import { describe, expect, it } from 'vitest'
import { LAYOUT } from '../src/constant'
import { createSheetGeometry, bindBandY } from '../src/geometry'

describe('SheetGeometry', () => {
  it('column metrics exist; Y anchors start at 0 until bindBandY', () => {
    const g = createSheetGeometry()
    expect(g.gridX0).toBe(LAYOUT.padding + LAYOUT.axisPulseWidth + LAYOUT.axisTempWidth)
    expect(g.dayMetaY).toBe(0)
  })

  it('bindBandY sets all band Y to cursor', () => {
    const g = bindBandY(createSheetGeometry(), 120)
    expect(g.dayMetaY).toBe(120)
    expect(g.gridY0).toBe(120)
    expect(g.bottomY).toBe(120)
  })
})
