import { describe, expect, it } from 'vitest'

import { CeSheetBridge } from '../src/ce'
import type { CeEditorHandle, CeControlPropertiesUpdate } from '../src/ce/types'
import { SheetEngine } from '../src/engine/sheetEngine'

/**
 * 机制台账·CE 显隐同步组（TDD）。
 * 缺陷：脚本/uiExpr 显隐对 dom-gui 生效（FormField 按 visible 渲染），
 * 但 CeSheetBridge 未订阅 onVisibilityChange、push 不读 ui.visible → CE 不隐藏。
 * 修复目标：bridge 订阅 onVisibilityChange 并推 CE control.hide；pushAll 对齐初始 visible。
 */

function makeEditor() {
  const props: CeControlPropertiesUpdate[] = []
  const editor: CeEditorHandle = {
    getControlList: () => [],
    getControlByConceptId: () => null,
    setControlValues: () => {},
    setControlProperties: (u) => {
      props.push(...u)
    },
    insertControl: () => {},
    setEditorMode: () => {},
    setReadonly: () => {},
    onControlContentChange: () => () => {},
    onControlFocus: () => () => {},
    getDocument: () => ({}),
    setDocument: () => {},
    destroy: () => {},
  }
  return { editor, props }
}

function hideProp(props: CeControlPropertiesUpdate[], code: string): boolean | undefined {
  for (let i = props.length - 1; i >= 0; i--) {
    const u = props[i]!
    if (u.conceptId === code && 'hide' in u.properties) return u.properties.hide as boolean
  }
  return undefined
}

function underlineProp(props: CeControlPropertiesUpdate[], code: string): boolean | undefined {
  for (let i = props.length - 1; i >= 0; i--) {
    const u = props[i]!
    if (u.conceptId === code && 'underline' in u.properties) return u.properties.underline as boolean
  }
  return undefined
}

async function makeEngine() {
  const e = new SheetEngine()
  e.loadConfig({
    code: 'VIS',
    name: '显隐',
    items: [
      { code: 'A', caption: 'A', controlType: 'Text', sortOrder: 1 },
      {
        code: 'B',
        caption: 'B',
        controlType: 'Text',
        sortOrder: 2,
        triggerFields: 'A',
        uiExpr: "SELECT CASE WHEN @Item.A.Value = 'hide' THEN 0 ELSE 1 END AS visible",
      },
    ],
  })
  await e.createData('VIS')
  return e
}

describe('CE 显隐同步（uiExpr visible → control.hide）', () => {
  it('脚本隐藏 → CE control.hide=true；恢复 → hide=false', async () => {
    const e = await makeEngine()
    const { editor, props } = makeEditor()
    const bridge = new CeSheetBridge(e, editor)
    bridge.bind()

    await e.setFieldValue('A', 'hide', 'hide')
    expect(e.getFieldState('B').ui.visible).toBe(0)
    expect(hideProp(props, 'B')).toBe(true)
    // CE 下划线不检查 hide，隐藏时须一并关掉，否则残留
    expect(underlineProp(props, 'B')).toBe(false)

    await e.setFieldValue('A', 'show', 'show')
    expect(e.getFieldState('B').ui.visible).toBe(1)
    expect(hideProp(props, 'B')).toBe(false)
    expect(underlineProp(props, 'B')).toBe(true)
    bridge.unbind()
  })

  it('pushAll 对齐初始 visible（静态 Hide → hide=true）', async () => {
    const e = new SheetEngine()
    e.loadConfig({
      code: 'VIS2',
      name: '显隐2',
      items: [
        { code: 'H', caption: 'H', controlType: 'Text', sortOrder: 1, extProperties: { Hide: 1 } },
        { code: 'V', caption: 'V', controlType: 'Text', sortOrder: 2 },
      ],
    })
    await e.createData('VIS2')
    const { editor, props } = makeEditor()
    const bridge = new CeSheetBridge(e, editor)
    bridge.bind()
    bridge.pushAll()
    expect(hideProp(props, 'H')).toBe(true)
    expect(hideProp(props, 'V')).toBe(false)
    bridge.unbind()
  })
})
