import { describe, expect, it } from 'vitest'
import { normalizeLabelLayout } from '../composables/useLabelLayout'
import { defaultWristLabelLayout } from '../data/defaultWristLabel'

describe('normalizeLabelLayout', () => {
  it('falls back to default on invalid', () => {
    const layout = normalizeLabelLayout(null)
    expect(layout.name).toBe(defaultWristLabelLayout.name)
    expect(layout.widthMm).toBe(defaultWristLabelLayout.widthMm)
  })

  it('keeps mm size and widgets', () => {
    const layout = normalizeLabelLayout({
      version: 1,
      name: '院配腕带',
      widthMm: 280,
      heightMm: 30,
      widgets: [{ id: 'a', type: 'dataText', x: 1, y: 2, w: 10, h: 5, bind: 'name' }],
    })
    expect(layout.name).toBe('院配腕带')
    expect(layout.widthMm).toBe(280)
    expect(layout.heightMm).toBe(30)
    expect(layout.widgets).toHaveLength(1)
    expect(layout.widgets[0]!.bind).toBe('name')
  })
})
