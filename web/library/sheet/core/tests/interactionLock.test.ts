import { describe, expect, it } from 'vitest'

import { SheetEngine } from '../src/engine/sheetEngine'
import type { SheetConfigData } from '../src/types/config'

const cfg: SheetConfigData = {
  code: 'LOCK_DEMO',
  name: '交互锁',
  items: [
    { code: 'A', caption: '字段A', controlType: 'Text', sortOrder: 1 },
    {
      code: 'B',
      caption: '字段B',
      controlType: 'Text',
      sortOrder: 2,
      uiExpr: 'JS: return { readonly: 0 };',
    },
  ],
}

describe('整张文书 interactionMode', () => {
  it('readonly 强制锁字段；项级 readonly=0 不能放开', async () => {
    const engine = new SheetEngine({ interactionMode: 'readonly' })
    engine.loadConfig(cfg)
    await engine.createData('LOCK_DEMO')

    expect(engine.getFieldState('A').ui.isReadonly).toBe(1)
    expect(engine.getFieldState('B').ui.isReadonly).toBe(1)
    expect(engine.getFieldState('A').ui.disabled).toBe(1)

    await engine.setFieldValue('A', 'x', 'x')
    expect(engine.getFieldValue('A')?.value).toBeNull()
  })

  it('disabled 带 disabled 标记；切换回 edit 可写', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(cfg)
    await engine.createData('LOCK_DEMO')
    engine.setInteractionMode('disabled')

    expect(engine.getFieldState('A').ui.isReadonly).toBe(1)
    expect(engine.getFieldState('A').ui.disabled).toBe(1)

    engine.setInteractionMode('edit')
    await engine.setFieldValue('A', 'ok', 'ok')
    expect(engine.getFieldValue('A')?.value).toBe('ok')
  })

  it('项级 ReadOnly 同步置 disabled（灰禁，与禁用同观感）', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'ITEM_RO',
      name: '项只读',
      items: [
        {
          code: 'LEVEL',
          caption: '分层',
          controlType: 'Radio',
          sortOrder: 1,
          extProperties: { ReadOnly: 1 },
          options: [
            { value: 'L', text: '低危' },
            { value: 'H', text: '高危' },
          ],
        },
      ],
    })
    await engine.createData('ITEM_RO')
    expect(engine.getFieldState('LEVEL').ui.isReadonly).toBe(1)
    expect(engine.getFieldState('LEVEL').ui.disabled).toBe(1)
  })
})
