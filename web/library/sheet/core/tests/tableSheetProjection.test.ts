import { describe, expect, it } from 'vitest'
import { SheetEngine } from '../src/engine/sheetEngine'
import { builtins } from '../src/builtins'
import { rewriteTemplateSql } from '../src/script/sql/rewrite'
import { normalizeTriggerToken } from '../src/engine/triggerTokens'
import {
  buildTableSheetColumnDataBag,
  createTableSheetRow,
  type SheetConfigData,
  type TableSheetSession,
} from '../src'

const childConfig: SheetConfigData = {
  code: 'IO_CHILD',
  name: '出入量行',
  items: [
    { code: 'IN_AMOUNT', caption: '入量', controlType: 'Number', sortOrder: 1 },
    { code: 'NOTE', caption: '说明', controlType: 'Text', sortOrder: 2 },
  ],
}

describe('TableSheet column → $Data projection', () => {
  it('buildTableSheetColumnDataBag: per-column value/text/score arrays', async () => {
    const r1 = await createTableSheetRow({
      config: childConfig,
      patientId: 'P1',
      visitId: null,
    })
    const r2 = await createTableSheetRow({
      config: childConfig,
      patientId: 'P1',
    })
    await r1.engine.setFieldValue('IN_AMOUNT', '10', '10')
    await r1.engine.setFieldValue('NOTE', 'a', '发热')
    await r2.engine.setFieldValue('IN_AMOUNT', '20', '20')
    await r2.engine.setFieldValue('NOTE', 'b', '咳嗽')

    const session: TableSheetSession = {
      childSheetCode: childConfig.code,
      config: childConfig,
      rows: [r1, r2],
      context: {
        parentSheetCode: 'PARENT',
        parentItemCode: 'IO_ROWS',
        childSheetCode: childConfig.code,
        params: {},
      },
    }
    const bag = buildTableSheetColumnDataBag(session)
    expect(bag.IN_AMOUNT).toEqual({
      value: [10, 20],
      text: ['10', '20'],
      score: [0, 0],
    })
    expect(bag.NOTE).toEqual({
      value: ['a', 'b'],
      text: ['发热', '咳嗽'],
      score: [0, 0],
    })
  })

  it('buildTableSheetColumnDataBag: includes Hidden derived columns', async () => {
    const withHidden: SheetConfigData = {
      code: 'IO_CHILD_H',
      name: '出入量行',
      items: [
        { code: 'OUT_TYPE', caption: '出量类型', controlType: 'Select', sortOrder: 1 },
        { code: 'OUT_VALUE', caption: '出量', controlType: 'Number', sortOrder: 2 },
        {
          code: 'URINE_ML',
          caption: '尿量派生',
          controlType: 'Hidden',
          sortOrder: 3,
          dataExpr:
            "SELECT CASE WHEN @Item.OUT_TYPE.Value = 'NIAO' THEN @Item.OUT_VALUE.Value ELSE '' END AS value, CASE WHEN @Item.OUT_TYPE.Value = 'NIAO' THEN @Item.OUT_VALUE.Value ELSE '' END AS text",
          triggerFields: 'OUT_TYPE,OUT_VALUE',
        },
      ],
    }
    const urine = await createTableSheetRow({ config: withHidden, patientId: 'P1' })
    const other = await createTableSheetRow({ config: withHidden, patientId: 'P1' })
    await urine.engine.setFieldValue('OUT_TYPE', 'NIAO', '尿液')
    await urine.engine.setFieldValue('OUT_VALUE', '300', '300')
    await other.engine.setFieldValue('OUT_TYPE', 'OUTU', '呕吐')
    await other.engine.setFieldValue('OUT_VALUE', '50', '50')

    const session: TableSheetSession = {
      childSheetCode: withHidden.code,
      config: withHidden,
      rows: [urine, other],
      context: {
        parentSheetCode: 'PARENT',
        parentItemCode: 'ITEM_TABLE',
        childSheetCode: withHidden.code,
        params: {},
      },
    }
    const bag = buildTableSheetColumnDataBag(session)
    // DataSourceBag 的值是 unknown（通用袋），这里取列投影的具体形状断言
    const urineMl = bag.URINE_ML as { value: unknown[]; text: string[]; score: unknown[] }
    expect(urineMl.value).toEqual(['300', ''])
    expect(builtins.sum(urineMl.value)).toBe(300)
  })

  it('rewrite: 3-level and 4-level $Data', () => {
    expect(rewriteTemplateSql('$sum($Data.IO_ROWS.IN_AMOUNT)')).toBe(
      "F_SUM(DATA('IO_ROWS', 'IN_AMOUNT'))",
    )
    expect(rewriteTemplateSql('$sum($Data.IO_ROWS.IN_AMOUNT.value)')).toBe(
      "F_SUM(DATA('IO_ROWS', 'IN_AMOUNT', 'value'))",
    )
    expect(rewriteTemplateSql("$join($Data.IO_ROWS.NOTE.text, '、')")).toBe(
      "F_JOIN(DATA('IO_ROWS', 'NOTE', 'text'), '、')",
    )
  })

  it('trigger tokens: column and attr paths', () => {
    expect(normalizeTriggerToken('$DATA.IO_ROWS.IN_AMOUNT')).toBe('$DATA.IO_ROWS.IN_AMOUNT')
    expect(normalizeTriggerToken('$DATA.IO_ROWS.IN_AMOUNT.Value')).toBe(
      '$DATA.IO_ROWS.IN_AMOUNT.value',
    )
    expect(normalizeTriggerToken('$DATA.IO_ROWS.NOTE.text')).toBe('$DATA.IO_ROWS.NOTE.text')
    expect(normalizeTriggerToken('$DATA.IO_ROWS.NOTE.bad')).toBeNull()
  })

  it('$sum / $join via explicit attrs; 3-level = .value', async () => {
    expect(builtins.sum([10, 20, null, 30])).toBe(60)
    expect(builtins.join(['发热', '', '咳嗽'], '、')).toBe('发热、咳嗽')

    const parent: SheetConfigData = {
      code: 'PARENT',
      name: '父单',
      items: [
        {
          code: 'IO_ROWS',
          caption: '出入量',
          controlType: 'TableSheet',
          extProperties: { childSheetCode: 'IO_CHILD' },
        },
        {
          code: 'totalIn',
          caption: '合计',
          controlType: 'Hidden',
          dataExpr:
            'SELECT $sum($Data.IO_ROWS.IN_AMOUNT.value) AS value, $sum($Data.IO_ROWS.IN_AMOUNT) AS text',
          triggerFields: '$DATA.IO_ROWS.IN_AMOUNT.value',
        },
        {
          code: 'notes',
          caption: '说明汇总',
          controlType: 'Hidden',
          dataExpr:
            "SELECT $join($Data.IO_ROWS.NOTE.text, '、') AS value, $join($Data.IO_ROWS.NOTE.text, '、') AS text",
          triggerFields: '$DATA.IO_ROWS.NOTE.text',
        },
      ],
    }

    const engine = new SheetEngine()
    engine.loadConfig(parent)
    await engine.createData('PARENT', 'P1', null)

    await engine.writeDataBagSource('IO_ROWS', {
      IN_AMOUNT: { value: [10, 20], text: ['10', '20'], score: [null, null] },
      NOTE: { value: ['a', 'b'], text: ['发热', '咳嗽'], score: [null, null] },
    })

    expect(engine.getDataBag().IO_ROWS).toEqual({
      IN_AMOUNT: { value: [10, 20], text: ['10', '20'], score: [null, null] },
      NOTE: { value: ['a', 'b'], text: ['发热', '咳嗽'], score: [null, null] },
    })
    expect(engine.getFieldValue('totalIn')?.value).toBe('30')
    expect(engine.getFieldValue('notes')?.value).toBe('发热、咳嗽')
  })
})
