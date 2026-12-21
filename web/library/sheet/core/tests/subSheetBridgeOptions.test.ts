import { describe, expect, it, vi } from 'vitest'

import { CeSubSheetBridge } from '../src/ce/subSheetBridge'
import type { CeEditorHandle } from '../src/ce/types'
import { SheetEngine } from '../src/engine/sheetEngine'
import { assignTempCodesForRow } from '../src/tableSheet'
import type { SheetConfigData } from '../src/types/config'

function ioLineConfig(): SheetConfigData {
  return {
    code: 'IO_LINE',
    name: '出入明细行',
    items: [
      {
        code: 'DIRECTION',
        caption: '方向',
        controlType: 'Select',
        sortOrder: 1,
        options: [
          { value: 'IN', text: '入量' },
          { value: 'OUT', text: '出量' },
        ],
      },
      {
        code: 'ITEM',
        caption: '项目',
        controlType: 'Select',
        sortOrder: 2,
        triggerFields: 'DIRECTION',
        optionSourceScript: `
SELECT value, text FROM (
  SELECT 'WATER' AS value, '饮水' AS text, 1 AS ord WHERE @Item.DIRECTION.Value = 'IN'
  UNION ALL
  SELECT 'URINE' AS value, '尿量' AS text, 2 AS ord WHERE @Item.DIRECTION.Value = 'OUT'
) ORDER BY ord
`,
      },
      {
        code: 'HINT',
        caption: '提示',
        controlType: 'Text',
        sortOrder: 3,
        triggerFields: 'DIRECTION',
        dataExpr:
          "SELECT CASE WHEN @Item.DIRECTION.Value = 'IN' THEN '入' WHEN @Item.DIRECTION.Value = 'OUT' THEN '出' ELSE '' END AS value, CASE WHEN @Item.DIRECTION.Value = 'IN' THEN '入' WHEN @Item.DIRECTION.Value = 'OUT' THEN '出' ELSE '' END AS text",
        uiExpr:
          "SELECT CASE WHEN @Item.DIRECTION.Value = 'OUT' THEN 1 ELSE 0 END AS required",
      },
    ],
  }
}

function mockEditor() {
  let contentHandler:
    | ((p: { conceptId?: string | null; value?: string | null; code?: string | null }) => void)
    | null = null
  let focusHandler: ((p: { conceptId?: string | null }) => void) | null = null
  const setControlProperties = vi.fn()
  const setControlValues = vi.fn()
  const handle: CeEditorHandle = {
    getControlList: () => [],
    getControlByConceptId: () => null,
    setControlValues,
    setControlProperties,
    insertControl: () => {},
    setEditorMode: () => {},
    setReadonly: () => {},
    onControlContentChange: (handler) => {
      contentHandler = handler
      return () => {
        contentHandler = null
      }
    },
    onControlFocus: (handler) => {
      focusHandler = handler
      return () => {
        focusHandler = null
      }
    },
    getDocument: () => ({}),
    setDocument: () => {},
    destroy: () => {},
  }
  return {
    handle,
    setControlProperties,
    setControlValues,
    fireContent: (conceptId: string, value: string, code?: string) => {
      contentHandler?.({ conceptId, value, code: code ?? value })
    },
    fireFocus: (conceptId: string | null) => {
      focusHandler?.({ conceptId })
    },
  }
}

describe('CeSubSheetBridge 表内联动回写', () => {
  it('改方向时即时推 ITEM valueSets；本格值不回写，兄弟列 dataExpr 值会推', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(ioLineConfig())
    await engine.createData('IO_LINE', 'P1', 'V1')
    assignTempCodesForRow(engine, 'row1')
    const dir = engine.getItem('DIRECTION')!
    const item = engine.getItem('ITEM')!
    const hint = engine.getItem('HINT')!

    const ed = mockEditor()
    const bridge = new CeSubSheetBridge(ed.handle)
    bridge.bind([{ rowId: 'row1', engine }])

    ed.fireFocus(dir.tempCode!)
    // OUT：同时验证 optionSource / dataExpr / uiExpr.required
    ed.fireContent(dir.tempCode!, 'OUT', 'OUT')
    await vi.waitFor(() => {
      expect(engine.getFieldState('ITEM').options.map((o) => o.value)).toEqual(['URINE'])
      expect(engine.getFieldValue('HINT')?.value).toBe('出')
      expect(engine.getFieldState('HINT').ui.required).toBe(1)
    })
    await Promise.resolve()
    await Promise.resolve()

    const optionCalls = ed.setControlProperties.mock.calls.filter((args) => {
      const u = args[0]?.[0]
      return u?.conceptId === item.tempCode && Array.isArray(u?.properties?.valueSets)
    })
    expect(optionCalls.length).toBeGreaterThan(0)
    const lastSets = optionCalls[optionCalls.length - 1][0][0].properties.valueSets as Array<{
      code: string
      value: string
    }>
    expect(lastSets.map((s) => s.code)).toEqual(['URINE'])

    // 本格 DIRECTION：录入中不回写值（防回声）
    const dirValueWrites = ed.setControlValues.mock.calls.filter((args) =>
      args[0]?.some((u: { conceptId?: string }) => u.conceptId === dir.tempCode),
    )
    expect(dirValueWrites).toHaveLength(0)

    // 兄弟 HINT：dataExpr 结果应即时推到 CE
    const hintValueWrites = ed.setControlValues.mock.calls.filter((args) =>
      args[0]?.some((u: { conceptId?: string }) => u.conceptId === hint.tempCode),
    )
    expect(hintValueWrites.length).toBeGreaterThan(0)

    // uiExpr 动态必填也应推 prefix
    const requiredCalls = ed.setControlProperties.mock.calls.filter((args) => {
      const u = args[0]?.[0]
      return u?.conceptId === hint.tempCode && u?.properties?.prefix != null
    })
    expect(requiredCalls.length).toBeGreaterThan(0)

    bridge.unbind()
  })

  it('失焦后补推被挡住的本格值', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(ioLineConfig())
    await engine.createData('IO_LINE', 'P1', 'V1')
    assignTempCodesForRow(engine, 'row1')
    const dir = engine.getItem('DIRECTION')!

    const ed = mockEditor()
    const bridge = new CeSubSheetBridge(ed.handle)
    bridge.bind([{ rowId: 'row1', engine }])

    ed.fireFocus(dir.tempCode!)
    ed.fireContent(dir.tempCode!, 'OUT', 'OUT')
    await vi.waitFor(() => {
      expect(engine.getFieldValue('DIRECTION')?.value).toBe('OUT')
    })
    await Promise.resolve()
    await Promise.resolve()

    const valuesBeforeBlur = ed.setControlValues.mock.calls.length
    ed.fireFocus(null)
    expect(ed.setControlValues.mock.calls.length).toBeGreaterThan(valuesBeforeBlur)

    bridge.unbind()
  })
})
