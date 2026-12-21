import { describe, expect, it } from 'vitest'
import { SheetEngine } from '../src/engine/sheetEngine'
import {
  isCeBindableControlType,
  isHiddenControlType,
  isPresentationOmittedControlType,
  type SheetConfigData,
} from '../src'

const config: SheetConfigData = {
  code: 'HIDDEN_DEMO',
  name: 'Hidden demo',
  items: [
    {
      code: 'visibleAmt',
      caption: '可见金额',
      controlType: 'Number',
      sortOrder: 1,
    },
    {
      code: 'storeTotal',
      caption: '隐藏合计',
      controlType: 'Hidden',
      sortOrder: 2,
      dataExpr: 'SELECT @Item.visibleAmt AS value, @Item.visibleAmt AS text',
      triggerFields: 'visibleAmt',
    },
    {
      code: 'label',
      caption: '标签',
      controlType: 'Text',
      sortOrder: 3,
      dataExpr: 'SELECT @Item.storeTotal AS value, @Item.storeTotal AS text',
      triggerFields: 'storeTotal',
    },
  ],
}

describe('Hidden control type', () => {
  it('helpers: Hidden is omitted from presentation, not CE-bindable', () => {
    expect(isHiddenControlType('Hidden')).toBe(true)
    expect(isPresentationOmittedControlType('Hidden')).toBe(true)
    expect(isCeBindableControlType('Hidden')).toBe(false)
  })

  it('runs dataExpr, triggers downstream, persists in exportJSON', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(config)
    await engine.createData('HIDDEN_DEMO', 'P1', 'V1')

    const store = engine.getSheet()!.getItem('storeTotal')!
    expect(store.ui.visible).toBe(0)
    expect(store.isHidden).toBe(1)

    await engine.setFieldValue('visibleAmt', '12', '12')

    expect(engine.getFieldValue('storeTotal')?.value).toBe('12')
    expect(engine.getFieldValue('label')?.value).toBe('12')

    const exported = engine.exportJSON()
    expect(exported.details.storeTotal?.value).toBe('12')
  })

  it('HideClear does not clear Hidden storage field', async () => {
    const eng = new SheetEngine()
    eng.loadConfig({
      code: 'H2',
      name: 'H2',
      items: [
        {
          code: 'src',
          caption: '源',
          controlType: 'Text',
          sortOrder: 1,
        },
        {
          code: 'slot',
          caption: '槽',
          controlType: 'Hidden',
          sortOrder: 2,
          extProperties: { HideClear: 1 },
          dataExpr: 'SELECT @Item.src AS value, @Item.src AS text',
          triggerFields: 'src',
        },
      ],
    })
    await eng.createData('H2', 'P1', null)
    await eng.setFieldValue('src', 'keep', 'keep')
    expect(eng.getFieldValue('slot')?.value).toBe('keep')
    expect(eng.getSheet()!.getItem('slot')!.ui.visible).toBe(0)
  })
})
