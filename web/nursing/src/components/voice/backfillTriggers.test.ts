import { describe, expect, it } from 'vitest'
import { SheetEngine } from '@sheet/core'
import type { SheetConfigData } from '@sheet/core'

function config(): SheetConfigData {
  return {
    code: 'VOICE_BACKFILL_TEST',
    name: '语音回填测试',
    items: [
      { code: 'SOURCE', caption: '源字段', controlType: 'Text' },
      {
        code: 'DEPENDENT',
        caption: '依赖字段',
        controlType: 'Text',
        triggerFields: 'SOURCE',
        dataExpr: "JS: return { value: 'dependent', text: 'dependent' }",
      },
    ],
  } as SheetConfigData
}

describe('voice backfill', () => {
  it('setFieldValue 与人工输入共用引擎写入链路，并触发依赖脚本', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(config())
    await engine.createData('VOICE_BACKFILL_TEST')
    const changed: string[] = []
    engine.subscribe({
      onFieldChange: (code) => {
        changed.push(code)
      },
    })

    await engine.setFieldValue('SOURCE', '1', '1')

    expect(changed).toContain('SOURCE')
    expect(engine.getFieldValue('DEPENDENT')?.value).toBe('dependent')
  })
})
