import { describe, expect, it } from 'vitest'

import { SheetEngine } from '../src/engine/sheetEngine'
import { SheetItem } from '../src/entities/meta/SheetItem'
import { parseExtBool } from '../src/utils/extBool'
import type { SheetConfigData } from '../src/types/config'

describe('HideClear 默认与解析', () => {
  it('parseExtBool 识别 true/1/字符串', () => {
    expect(parseExtBool(true)).toBe(true)
    expect(parseExtBool(1)).toBe(true)
    expect(parseExtBool('1')).toBe(true)
    expect(parseExtBool(false)).toBe(false)
    expect(parseExtBool(0)).toBe(false)
    expect(parseExtBool(undefined)).toBeNull()
  })

  it('未配置 HideClear 为 0；仅显式 1 才清空', () => {
    const dynamic = new SheetItem({ code: 'B', caption: 'B', controlType: 'Text' })
    expect(dynamic.hideClear).toBe(0)

    const backend = new SheetItem({
      code: 'H',
      caption: 'H',
      controlType: 'Text',
      extProperties: { Hide: 1 },
    })
    expect(backend.hideClear).toBe(0)

    const explicit = new SheetItem({
      code: 'C',
      caption: 'C',
      controlType: 'Text',
      extProperties: { Hide: 1, HideClear: 1 },
    })
    expect(explicit.hideClear).toBe(1)

    const explicitOff = new SheetItem({
      code: 'D',
      caption: 'D',
      controlType: 'Text',
      extProperties: { HideClear: 0 },
    })
    expect(explicitOff.hideClear).toBe(0)
  })

  it('toJSON 开关为 0/1', () => {
    const item = new SheetItem({
      code: 'X',
      caption: 'X',
      controlType: 'Text',
      extProperties: { Required: 1, Hide: 1, ReadOnly: 1 },
    })
    const json = item.toJSON()
    expect(json.extProperties?.Required).toBe(1)
    expect(json.extProperties?.Hide).toBe(1)
    expect(json.extProperties?.ReadOnly).toBe(1)
    item.resetRuntime()
    expect(item.ui.isReadonly).toBe(1)
  })
})

describe('HideClear 回显仅不清空', () => {
  const config: SheetConfigData = {
    code: 'HC',
    name: 'hc',
    items: [
      {
        code: 'H',
        caption: '隐藏可清',
        controlType: 'Text',
        sortOrder: 1,
        extProperties: { Hide: 1, HideClear: 1 },
        dataExpr: "SELECT 'computed' AS value, 'computed' AS text",
      },
    ],
  }

  it('importJSON 不清空，且不重跑 dataExpr（保留草稿已存值）', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(config)
    await engine.importJSON({
      record: {
        id: 1,
        sheetCode: 'HC',
        patientId: 'P1',
        visitId: 'V1',
        status: 1,
        score: 0,
      },
      details: {
        H: { value: 'saved', text: 'saved', additionalText: null, score: 0 },
      },
    })
    expect(engine.getSheet()!.getItem('H')!.ui.visible).toBe(0)
    expect(engine.getFieldValue('H')?.value).toBe('saved')
  })
})
