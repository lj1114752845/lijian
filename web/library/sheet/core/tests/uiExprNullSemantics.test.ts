import { describe, expect, it } from 'vitest'

import { SheetEngine } from '../src/engine/sheetEngine'
import type { SheetConfigData } from '../src/types/config'

/**
 * uiExpr 三值逻辑探针：触发项未填（NULL）时 != 与 = 表达式的显隐语义。
 * 背景：正式文书条件显隐（疼痛 NRS>0 显示处理组）用 != '0'，
 * SQL 中 NULL != '0' 结果为 UNKNOWN → CASE ELSE 0 → 未选即隐藏。
 */
function cfg(uiExpr: string): SheetConfigData {
  return {
    code: 'NULL_SEM',
    name: '空值语义',
    items: [
      { code: 'NRS', caption: '评分', controlType: 'Radio', sortOrder: 1 },
      {
        code: 'DEP',
        caption: '依赖项',
        controlType: 'Text',
        sortOrder: 2,
        triggerFields: 'NRS',
        uiExpr,
        extProperties: { HideClear: 1 },
      },
    ],
  }
}

describe('uiExpr NULL 语义', () => {
  it("!= '0'：触发项未选时依赖项隐藏（NULL!=x → UNKNOWN → ELSE 0）", async () => {
    const e = new SheetEngine()
    e.loadConfig(cfg("SELECT CASE WHEN @Item.NRS.Value != '0' THEN 1 ELSE 0 END AS visible"))
    await e.createData('NULL_SEM')
    expect(e.getFieldState('DEP').ui.visible).toBe(0)
    await e.setFieldValue('NRS', '3', '3')
    expect(e.getFieldState('DEP').ui.visible).toBe(1)
    await e.setFieldValue('NRS', '0', '0')
    expect(e.getFieldState('DEP').ui.visible).toBe(0)
  })

  it("= 'Y'：触发项未选时依赖项同样隐藏（正向条件无 NULL 陷阱）", async () => {
    const e = new SheetEngine()
    e.loadConfig(cfg("SELECT CASE WHEN @Item.NRS.Value = 'Y' THEN 1 ELSE 0 END AS visible"))
    await e.createData('NULL_SEM')
    expect(e.getFieldState('DEP').ui.visible).toBe(0)
    await e.setFieldValue('NRS', 'Y', 'Y')
    expect(e.getFieldState('DEP').ui.visible).toBe(1)
  })
})
