import { describe, expect, it } from 'vitest'

import { SheetEngine } from '../src/engine/sheetEngine'
import type { SheetConfigData } from '../src/types/config'
import { resetLogger, setLogger } from '../src/utils/logger'

/** 最小模板：A → B → C 计算链（B/C 的 dataExpr 自算自写，triggerFields 联动） */
function makeConfig(): SheetConfigData {
  const items: SheetConfigData['items'] = [
    {
      code: 'A',
      caption: 'A',
      controlType: 'Text',
      sortOrder: 1,
    },
    {
      code: 'B',
      caption: 'B',
      controlType: 'Text',
      sortOrder: 2,
      triggerFields: 'A',
      dataExpr: 'SELECT @Item.A.Value AS value',
    },
    {
      code: 'C',
      caption: 'C',
      controlType: 'Text',
      sortOrder: 3,
      triggerFields: 'B',
      dataExpr: 'SELECT @Item.B.Value AS value',
    },
  ]
  return { code: 'TEST', name: '联动测试', items }
}

function makeEngine(config: SheetConfigData): SheetEngine {
  const engine = new SheetEngine()
  engine.loadConfig(config)
  return engine
}

describe('联动引擎', () => {
  it('A→B→C 级联传播', async () => {
    const engine = makeEngine(makeConfig())
    await engine.createData('TEST')
    await engine.setFieldValue('A', 'X', 'X')
    expect(engine.getFieldValue('B')).toMatchObject({ value: 'X', text: 'X' })
    expect(engine.getFieldValue('C')).toMatchObject({ value: 'X', text: 'X' })
  })

  it('value 与 text 双比较：均同跳过传播，text 不同仍传播', async () => {
    const engine = makeEngine(makeConfig())
    await engine.createData('TEST')
    let changes = 0
    engine.subscribe({ onFieldChange: () => changes++ })
    await engine.setFieldValue('A', 'X', 'X')
    const countAfterFirst = changes
    await engine.setFieldValue('A', 'X', 'X') // 双同 → 跳过
    expect(changes).toBe(countAfterFirst)
    await engine.setFieldValue('A', 'X', '别的文本') // text 不同 → 传播
    expect(changes).toBeGreaterThan(countAfterFirst)
  })

  it('A→B→A 循环依赖截断并告警', async () => {
    const warnings: unknown[][] = []
    setLogger({ warn: (...args) => warnings.push(args) })
    try {
      const config = makeConfig()
      const a = config.items.find((i) => i.code === 'A')!
      a.triggerFields = 'C' // A 依赖 C，形成 A→B→C→A 环
      const engine = makeEngine(config)
      await engine.createData('TEST')
      await engine.setFieldValue('A', 'X', 'X')
      // 不抛异常、不无限循环；存在循环告警
      expect(warnings.some((w) => String(w[0]).includes('circular'))).toBe(true)
    } finally {
      resetLogger()
    }
  })

  it('深度超过 20 截断', async () => {
    const items: SheetConfigData['items'] = []
    for (let i = 0; i < 25; i++) {
      const code = `F${String(i).padStart(2, '0')}`
      // F(i) 从 F(i-1) 自算自写（值变化驱动级联，深度 +1/级）
      items.push({
        code: code,
        caption: code,
        controlType: 'Text',
        sortOrder: i + 1,
        triggerFields: i === 0 ? null : `F${String(i - 1).padStart(2, '0')}`,
        dataExpr:
          i === 0
            ? null
            : `SELECT @Item.F${String(i - 1).padStart(2, '0')}.Value AS value`,
      })
    }
    const warnings: unknown[][] = []
    setLogger({ warn: (...args) => warnings.push(args) })
    try {
      const engine = makeEngine({ code: 'DEEP', name: '深度测试', items })
      await engine.createData('DEEP')
      await engine.setFieldValue('F00', 'X', 'X')
      expect(warnings.some((w) => String(w[0]).includes('depth'))).toBe(true)
    } finally {
      resetLogger()
    }
  })

  it('依赖字段 sortOrder 更小：源字段写出后仍会再算一轮', async () => {
    const engine = makeEngine({
      code: 'REVISIT',
      name: '再访',
      items: [
        {
          code: 'B',
          caption: 'B',
          controlType: 'Text',
          sortOrder: 1,
          triggerFields: 'A',
          dataExpr:
            "JS: const v = (ctx.fields.A && ctx.fields.A.value) || ''; return { value: v + '-b', text: v + '-b' };",
        },
        {
          code: 'A',
          caption: 'A',
          controlType: 'Text',
          sortOrder: 2,
          triggerFields: '$SHEET',
          dataExpr: "SELECT 'src' AS value",
        },
      ],
    })
    await engine.createData('REVISIT')
    expect(engine.getFieldValue('A')?.value).toBe('src')
    expect(engine.getFieldValue('B')?.value).toBe('src-b')
  })

  it('triggerFields 含 $PARAM：setExternalParams 后重拉选项并规范化 allowAdditional', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'PARAM_OPT',
      name: '外部变量触发',
      items: [
        {
          code: 'SEL',
          caption: '选',
          controlType: 'Select',
          sortOrder: 1,
          triggerFields: '$PARAM',
          optionSourceScript:
            "JS: const d = ctx.param.dept || 'x'; return [{ value: d, text: d, allowAdditional: true }];",
        },
      ],
    })
    await engine.setExternalParams({ dept: 'ICU' })
    await engine.createData('PARAM_OPT')
    expect(engine.getFieldState('SEL').options[0]).toMatchObject({ value: 'ICU', allowAdditional: 1 })

    await engine.setExternalParams({ dept: 'ER' })
    expect(engine.getFieldState('SEL').options[0]).toMatchObject({ value: 'ER', allowAdditional: 1 })
  })

  it('triggerFields 可混写字段码与 $PARAM', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'PARAM_MIX',
      name: '混写',
      items: [
        { code: 'A', caption: 'A', controlType: 'Text', sortOrder: 1 },
        {
          code: 'SEL',
          caption: '选',
          controlType: 'Select',
          sortOrder: 2,
          triggerFields: 'A,$PARAM',
          optionSourceScript:
            "JS: return [{ value: String(ctx.param.dept || '') + '-' + ((ctx.fields.A && ctx.fields.A.value) || ''), text: 't' }];",
        },
      ],
    })
    await engine.setExternalParams({ dept: 'ICU' })
    await engine.createData('PARAM_MIX')
    await engine.setFieldValue('A', '1', '1')
    expect(engine.getFieldState('SEL').options[0]?.value).toBe('ICU-1')
    await engine.setExternalParams({ dept: 'ER' })
    expect(engine.getFieldState('SEL').options[0]?.value).toBe('ER-1')
  })

  it('字段码 PARAM 与保留字 $PARAM 互不干扰；光写 PARAM 不会跟 $Param', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'PARAM_CODE',
      name: '码不撞车',
      items: [
        { code: 'PARAM', caption: '叫PARAM的格子', controlType: 'Text', sortOrder: 1 },
        {
          code: 'B',
          caption: '跟字段 PARAM',
          controlType: 'Text',
          sortOrder: 2,
          triggerFields: 'PARAM',
          dataExpr: "JS: return { value: (ctx.fields.PARAM && ctx.fields.PARAM.value) || '', text: 'from-field' };",
        },
        {
          code: 'C',
          caption: '跟外部变量',
          controlType: 'Select',
          sortOrder: 3,
          triggerFields: '$PARAM',
          optionSourceScript: "JS: return [{ value: String(ctx.param.dept || ''), text: 'd' }];",
        },
      ],
    })
    await engine.setExternalParams({ dept: 'ICU' })
    await engine.createData('PARAM_CODE')
    await engine.setFieldValue('PARAM', 'hit', 'hit')
    expect(engine.getFieldValue('B')?.value).toBe('hit')
    expect(engine.getFieldState('C').options[0]?.value).toBe('ICU')
    await engine.setExternalParams({ dept: 'ER' })
    expect(engine.getFieldState('C').options[0]?.value).toBe('ER')
    expect(engine.getFieldValue('B')?.value).toBe('hit')
  })

  it('triggerFields 含 $SCORE：总分变化立即重算依赖字段；依赖项不计分', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'SCORE_TRIG',
      name: '总分触发',
      items: [
        {
          code: 'A',
          caption: 'A',
          controlType: 'Radio',
          sortOrder: 1,
          options: [
            { value: '0', text: '0', weightedScore: 0 },
            { value: '25', text: '25', weightedScore: 25 },
          ],
        },
        {
          code: 'LEVEL',
          caption: '分层',
          controlType: 'Radio',
          sortOrder: 2,
          triggerFields: '$SCORE',
          dataExpr:
            "SELECT CASE WHEN $Score < 25 THEN 'L' WHEN $Score < 45 THEN 'M' ELSE 'H' END AS value, CASE WHEN $Score < 25 THEN '低危' WHEN $Score < 45 THEN '中危' ELSE '高危' END AS text",
          options: [
            { value: 'L', text: '低危', weightedScore: 99 },
            { value: 'M', text: '中危', weightedScore: 99 },
            { value: 'H', text: '高危', weightedScore: 99 },
          ],
        },
      ],
    })
    await engine.createData('SCORE_TRIG')
    expect(engine.getFormData().record.score).toBe(0)
    expect(engine.getFieldValue('LEVEL')?.value).toBe('L')
    expect(engine.getFieldValue('LEVEL')?.score ?? 0).toBe(0)

    await engine.setFieldValue('A', '25', '25')
    expect(engine.getFormData().record.score).toBe(25)
    expect(engine.getFieldValue('LEVEL')?.value).toBe('M')
    expect(engine.getFieldValue('LEVEL')?.score ?? 0).toBe(0)
  })

  it('JS 可读 $Score 与 {code}.score', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'SCORE_JS',
      name: '脚本读分',
      items: [
        {
          code: 'ITEM_A',
          caption: 'A',
          controlType: 'Radio',
          sortOrder: 1,
          options: [
            { value: '10', text: '10', weightedScore: 10 },
            { value: '20', text: '20', weightedScore: 20 },
          ],
        },
        {
          code: 'OUT',
          caption: '出',
          controlType: 'Text',
          sortOrder: 2,
          triggerFields: '$SCORE',
          dataExpr: "JS: return { value: String($Score) + ':' + String({ITEM_A}.score), text: 't' };",
        },
      ],
    })
    await engine.createData('SCORE_JS')
    await engine.setFieldValue('ITEM_A', '20', '20')
    expect(engine.getFieldValue('OUT')?.value).toBe('20:20')
  })

  it('optionSource 本地 SQL 可读 @Item 并随 trigger 重载', async () => {
    const engine = makeEngine({
      code: 'OPT_SQL_ITEM',
      name: '方向筛项目',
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
      ],
    })
    await engine.createData('OPT_SQL_ITEM')
    expect(engine.getFieldState('ITEM').options).toEqual([])
    await engine.setFieldValue('DIRECTION', 'IN', '入量')
    expect(engine.getFieldState('ITEM').options.map((o) => o.value)).toEqual(['WATER'])
    await engine.setFieldValue('DIRECTION', 'OUT', '出量')
    expect(engine.getFieldState('ITEM').options.map((o) => o.value)).toEqual(['URINE'])
  })

  it('选项重拉后清掉不在新列表中的编码', async () => {
    const engine = makeEngine({
      code: 'STALE_OPT',
      name: '失效码',
      items: [
        { code: 'A', caption: 'A', controlType: 'Text', sortOrder: 1 },
        {
          code: 'B',
          caption: 'B',
          controlType: 'Select',
          sortOrder: 2,
          triggerFields: 'A',
          optionSourceScript:
            "JS: const a = (ctx.fields.A && ctx.fields.A.value) || ''; if (a === '1') return [{ value: 'x', text: 'X' }, { value: 'y', text: 'Y' }]; return [{ value: 'p', text: 'P' }];",
        },
      ],
    })
    await engine.createData('STALE_OPT')
    await engine.setFieldValue('A', '1', '1')
    await engine.setFieldValue('B', 'x', 'X', 'X')
    expect(engine.getFieldValue('B')?.value).toBe('x')
    await engine.setFieldValue('A', '2', '2')
    expect(engine.getFieldValue('B')?.value).toBeNull()
  })

  it('optionSource 失败保留旧列表', async () => {
    const engine = makeEngine({
      code: 'OPT_FAIL',
      name: '失败保旧',
      items: [
        { code: 'A', caption: 'A', controlType: 'Text', sortOrder: 1 },
        {
          code: 'B',
          caption: 'B',
          controlType: 'Select',
          sortOrder: 2,
          triggerFields: 'A',
          optionSourceScript:
            "JS: const a = (ctx.fields.A && ctx.fields.A.value) || ''; if (a === 'boom') throw new Error('fail'); return [{ value: 'ok', text: 'OK' }];",
        },
      ],
    })
    await engine.createData('OPT_FAIL')
    await engine.setFieldValue('A', '1', '1')
    expect(engine.getFieldState('B').options.map((o) => o.value)).toEqual(['ok'])
    await engine.setFieldValue('A', 'boom', 'boom')
    expect(engine.getFieldState('B').options.map((o) => o.value)).toEqual(['ok'])
  })

  it('importJSON sheetCode 不一致则抛错', async () => {
    const engine = makeEngine(makeConfig())
    await engine.createData('TEST')
    const data = engine.exportJSON()
    data.record.sheetCode = 'OTHER'
    await expect(engine.importJSON(data)).rejects.toThrow(/sheetCode mismatch/)
  })
})
