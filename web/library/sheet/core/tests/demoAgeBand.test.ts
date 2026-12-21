import { describe, expect, it } from 'vitest'

import { SheetEngine } from '../src/engine/sheetEngine'
import { DEMO_CONFIG, DEMO_ITEMS, DEMO_PARAMS } from '../../ce-demo/src/sample'

describe('demo ageBand', () => {
  it('dataExpr fills ageBand from $Param.AgeYears on create', async () => {
    const eng = new SheetEngine()
    eng.loadConfig({ ...DEMO_CONFIG, items: DEMO_ITEMS })
    await eng.setExternalParams(DEMO_PARAMS)
    await eng.createData(DEMO_CONFIG.code, 'p1', 'v1')
    const age = eng.getFieldState('ageBand')
    expect(age?.data.value).toBe('gte75')
    expect(age?.data.text).toBe('≥75岁')
  })
})
