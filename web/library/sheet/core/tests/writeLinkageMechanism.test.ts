import { describe, expect, it } from 'vitest'

import { SheetEngine } from '../src/engine/sheetEngine'
import type { SheetConfigData } from '../src/types/config'

/**
 * 机制台账·写值联动组（引擎级）。
 * 覆盖：triggerFields 链式重算、uiExpr 动态显隐 + HideClear 清空、
 * 项级只读、uiExpr 动态必填、整张写锁阻断 setFieldValue。
 * preload 链/越界已由 features.test.ts 覆盖；HideClear 解析/回显由 hideClear.test.ts 覆盖。
 */

function cfg(items: SheetConfigData['items']): SheetConfigData {
  return { code: 'WL_MECH', name: '写值联动', items }
}

describe('写值联动：triggerFields 链式', () => {
  it('A 变化 → B 重算 → C 重算', async () => {
    const e = new SheetEngine()
    e.loadConfig(
      cfg([
        { code: 'A', caption: 'A', controlType: 'Number', sortOrder: 1 },
        { code: 'B', caption: 'B', controlType: 'Number', sortOrder: 2, triggerFields: 'A', dataExpr: 'SELECT @Item.A.Value * 2 AS value' },
        { code: 'C', caption: 'C', controlType: 'Number', sortOrder: 3, triggerFields: 'B', dataExpr: 'SELECT @Item.B.Value + 1 AS value' },
      ]),
    )
    await e.createData('WL_MECH')
    await e.setFieldValue('A', '5', '5')
    expect(e.getFieldValue('B')?.value).toBe('10')
    expect(e.getFieldValue('C')?.value).toBe('11')
  })
})

describe('写值联动：uiExpr 动态显隐 + HideClear', () => {
  const hideCfg = cfg([
    { code: 'A', caption: 'A', controlType: 'Text', sortOrder: 1 },
    {
      code: 'B',
      caption: 'B',
      controlType: 'Text',
      sortOrder: 2,
      triggerFields: 'A',
      uiExpr: "SELECT CASE WHEN @Item.A.Value = 'hide' THEN 0 ELSE 1 END AS visible",
      extProperties: { HideClear: 1 },
    },
  ])

  it('A=hide → B 隐藏且值被清空', async () => {
    const e = new SheetEngine()
    e.loadConfig(hideCfg)
    await e.createData('WL_MECH')
    await e.setFieldValue('B', 'keep', 'keep')
    await e.setFieldValue('A', 'hide', 'hide')
    expect(e.getFieldState('B').ui.visible).toBe(0)
    expect(e.getFieldValue('B')?.value ?? null).toBeNull()
  })

  it('A 恢复 → B 重新可见', async () => {
    const e = new SheetEngine()
    e.loadConfig(hideCfg)
    await e.createData('WL_MECH')
    await e.setFieldValue('A', 'hide', 'hide')
    await e.setFieldValue('A', 'show', 'show')
    expect(e.getFieldState('B').ui.visible).toBe(1)
  })
})

describe('写值联动：只读与写锁', () => {
  it('项级 ReadOnly → getFieldState.isReadonly=1', async () => {
    const e = new SheetEngine()
    e.loadConfig(cfg([{ code: 'R', caption: 'R', controlType: 'Text', sortOrder: 1, extProperties: { ReadOnly: 1 } }]))
    await e.createData('WL_MECH')
    expect(e.getFieldState('R').ui.isReadonly).toBe(1)
  })

  it('整张非 edit 模式 → setFieldValue 被阻断', async () => {
    const e = new SheetEngine()
    e.loadConfig(cfg([{ code: 'A', caption: 'A', controlType: 'Text', sortOrder: 1 }]))
    await e.createData('WL_MECH')
    e.setInteractionMode('readonly')
    await e.setFieldValue('A', 'x', 'x')
    expect(e.getFieldValue('A')?.value ?? null).toBeNull()
  })
})

describe('写值联动：uiExpr 动态必填', () => {
  it('A=req → B 必填报错；A 改 → B 非必填', async () => {
    const e = new SheetEngine()
    e.loadConfig(
      cfg([
        { code: 'A', caption: 'A', controlType: 'Text', sortOrder: 1 },
        { code: 'B', caption: 'B', controlType: 'Text', sortOrder: 2, triggerFields: 'A', uiExpr: "SELECT CASE WHEN @Item.A.Value = 'req' THEN 1 ELSE 0 END AS required" },
      ]),
    )
    await e.createData('WL_MECH')
    await e.setFieldValue('A', 'req', 'req')
    const v1 = await e.validateAll()
    expect(v1.valid).toBe(false)
    expect(v1.errors['B']).toBeTruthy()
    await e.setFieldValue('A', 'opt', 'opt')
    const v2 = await e.validateAll()
    expect(v2.valid).toBe(true)
  })
})
