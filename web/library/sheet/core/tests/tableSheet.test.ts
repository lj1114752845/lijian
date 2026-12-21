import { describe, expect, it } from 'vitest'
import { SheetEngine } from '../src/engine/sheetEngine'
import { assertCeConceptAlignment } from '../src/ce/alignment'
import type { SheetConfigData } from '../src/types/config'
import {
  assignTempCodesForRow,
  buildTableSheetElementWithRows,
  buildTableSheetHeaderElement,
  composeParentRecordWithSubSheets,
  encodeSubSheetIds,
  isTableSheetControlType,
  isTableSheetTempConceptId,
  newRecordId,
  parseSubSheetIds,
  readChildSheetCode,
  readTableSheetWidth,
  ceContentWidth,
  snapshotRowItemsForTable,
  tableSheetColumnsFromConfig,
  loadTableSheetSession,
  createTableSheetRow,
} from '../src/tableSheet'
import type { TableSheetDataSource } from '../src/types/adapters'

const childConfig: SheetConfigData = {
  code: 'ALLERGY',
  name: '过敏史',
  items: [
    { code: 'DRUG', caption: '药物', controlType: 'Text', sortOrder: 1 },
    { code: 'LEVEL', caption: '程度', controlType: 'Select', sortOrder: 2, options: [
      { value: 'L', text: '轻' },
      { value: 'H', text: '重' },
    ] },
  ],
}

const parentConfig: SheetConfigData = {
  code: 'ADM',
  name: '入院评估',
  items: [
    { code: 'NOTE', caption: '备注', controlType: 'Text', sortOrder: 1 },
    {
      code: 'ALLERGY_ROWS',
      caption: '过敏史',
      controlType: 'TableSheet',
      sortOrder: 2,
      extProperties: { childSheetCode: 'ALLERGY', Required: 1 },
      // 误挂脚本也应被忽略
      dataExpr: "SELECT 'x' AS value",
      preloadScript: "SELECT 'y' AS value",
    },
  ],
}

describe('TableSheet config helpers', () => {
  it('isTableSheetControlType / readChildSheetCode / readTableSheetWidth', () => {
    expect(isTableSheetControlType('TableSheet')).toBe(true)
    expect(isTableSheetControlType('Text')).toBe(false)
    const item = parentConfig.items[1]!
    expect(readChildSheetCode(item)).toBe('ALLERGY')
    expect(readTableSheetWidth(item)).toBeNull()
    expect(readTableSheetWidth({ extProperties: { tableWidth: 400 } })).toBe(400)
    expect(readTableSheetWidth({ extProperties: { tableWidth: 0 } })).toBeNull()
    expect(readTableSheetWidth({ extProperties: { tableWidth: null } })).toBeNull()
  })

  it('encode / parse sub sheet ids', () => {
    expect(encodeSubSheetIds(['a', 'b', '', null])).toBe('a,b')
    expect(parseSubSheetIds('a, b,c')).toEqual(['a', 'b', 'c'])
    expect(parseSubSheetIds(null)).toEqual([])
  })

  it('newRecordId is 32 hex', () => {
    const id = newRecordId()
    expect(id).toMatch(/^[0-9a-f]{32}$/)
    expect(newRecordId()).not.toBe(id)
  })
})

describe('TableSheet engine', () => {
  it('does not run scripts on TableSheet item', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(parentConfig)
    await engine.createData('ADM', 'P1', 'V1')
    const cell = engine.getFieldValue('ALLERGY_ROWS')
    expect(cell?.value).toBeNull()
    expect(cell?.text).toBeNull()
  })

  it('required TableSheet fails validate when empty; passes with ids', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(parentConfig)
    await engine.createData('ADM', 'P1', 'V1')
    let r = await engine.validateAll()
    expect(r.valid).toBe(false)
    expect(r.errors.ALLERGY_ROWS?.length).toBeGreaterThan(0)

    await engine.setFieldValue('ALLERGY_ROWS', encodeSubSheetIds([newRecordId()]), null)
    r = await engine.validateAll()
    expect(r.errors.ALLERGY_ROWS).toBeUndefined()
  })

  it('exportJSON writes id list; tempCode not in details keys', async () => {
    const rowEngine = new SheetEngine()
    rowEngine.loadConfig(childConfig)
    const rowId = newRecordId()
    await rowEngine.createData('ALLERGY', 'P1', 'V1')
    rowEngine.getSheet()!.record.id = rowId
    assignTempCodesForRow(rowEngine, rowId)
    const drug = rowEngine.getSheet()!.getItem('DRUG')!
    expect(drug.tempCode).toBeTruthy()
    expect(isTableSheetTempConceptId(drug.tempCode)).toBe(true)
    await rowEngine.setFieldValue('DRUG', 'penicillin', '青霉素')

    const parent = new SheetEngine()
    parent.loadConfig(parentConfig)
    await parent.createData('ADM', 'P1', 'V1')
    const parentData = parent.exportJSON()
    const composed = composeParentRecordWithSubSheets(parentData, {
      ALLERGY_ROWS: [rowEngine.exportJSON()],
    })
    expect(composed.details.ALLERGY_ROWS?.value).toBe(rowId)
    expect(composed.subSheets?.ALLERGY_ROWS?.[0]?.details.DRUG?.value).toBe('penicillin')
    expect(Object.keys(composed.subSheets!.ALLERGY_ROWS![0]!.details)).not.toContain(
      drug.tempCode,
    )
  })

  it('two rows get different tempCodes for same item code', async () => {
    const mk = async () => {
      const e = new SheetEngine()
      e.loadConfig(childConfig)
      const id = newRecordId()
      await e.createData('ALLERGY', 'P1', null)
      e.getSheet()!.record.id = id
      assignTempCodesForRow(e, id)
      return e
    }
    const a = await mk()
    const b = await mk()
    expect(a.getSheet()!.getItem('DRUG')!.tempCode).not.toBe(
      b.getSheet()!.getItem('DRUG')!.tempCode,
    )
  })
})

describe('TableSheet CE document builders', () => {
  it('header only has one title row without controls', () => {
    const cols = tableSheetColumnsFromConfig(childConfig)
    const el = buildTableSheetHeaderElement({
      columns: cols.map((c) => ({ code: c.code, caption: c.caption })),
    })
    expect(el.type).toBe('table')
    expect(el.tableToolDisabled).toBeUndefined()
    const cg = el.colgroup as Array<{ width: number }>
    expect(cg).toHaveLength(2)
    expect(cg[0]!.width + cg[1]!.width).toBe(ceContentWidth())
    const trList = el.trList as Array<{ tdList: unknown[] }>
    expect(trList).toHaveLength(1)
    expect(trList[0]!.tdList).toHaveLength(2)
    const cell0 = trList[0]!.tdList[0] as { value: Array<{ type?: string; value?: string }> }
    expect(cell0.value[0]?.type).toBeUndefined()
    expect(cell0.value[0]?.value).toBe('药物')
  })

  it('header with contentWidth uses that total (tableWidth)', () => {
    const cols = tableSheetColumnsFromConfig(childConfig)
    const el = buildTableSheetHeaderElement({
      columns: cols.map((c) => ({ code: c.code, caption: c.caption })),
      contentWidth: 400,
    })
    const cg = el.colgroup as Array<{ width: number }>
    expect(cg.reduce((s, c) => s + c.width, 0)).toBe(400)
  })

  it('with rows locks table tools and keeps custom colgroup', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(childConfig)
    const rowId = newRecordId()
    await engine.createData('ALLERGY', 'P1', null)
    engine.getSheet()!.record.id = rowId
    assignTempCodesForRow(engine, rowId)
    const cols = tableSheetColumnsFromConfig(childConfig)
    const el = buildTableSheetElementWithRows({
      columns: cols,
      rows: [{ rowId, items: snapshotRowItemsForTable(engine) }],
      includeActionColumn: false,
      colgroup: [{ width: 200 }, { width: 80 }],
    })
    expect(el.tableToolDisabled).toBe(true)
    expect(el.colgroup).toEqual([{ width: 200 }, { width: 80 }])
  })

  it('action column: link-style add/delete; preview omits column', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(childConfig)
    const rowId = newRecordId()
    await engine.createData('ALLERGY', 'P1', null)
    engine.getSheet()!.record.id = rowId
    assignTempCodesForRow(engine, rowId)
    const cols = tableSheetColumnsFromConfig(childConfig)
    const el = buildTableSheetElementWithRows({
      columns: cols,
      rows: [{ rowId, items: snapshotRowItemsForTable(engine) }],
      parentItemCode: 'ALLERGY_ROWS',
      includeActionColumn: true,
    })
    const trList = el.trList as Array<{
      tdList: Array<{
        value: Array<{
          value?: string
          color?: string
          underline?: boolean
          extension?: { tableSheetAction?: string; rowId?: string }
        }>
      }>
    }>
    expect(trList).toHaveLength(2)
    expect(trList[0]!.tdList).toHaveLength(cols.length + 1)
    const add = trList[0]!.tdList[cols.length]!.value[0]!
    expect(add.value).toBe('新增')
    expect(add.color).toBe('#1677ff')
    expect(add.underline).toBe(true)
    expect(add.extension?.tableSheetAction).toBe('add')
    const del = trList[1]!.tdList[cols.length]!.value[0]!
    expect(del.value).toBe('删除')
    expect(del.color).toBe('#d03050')
    expect(del.underline).toBe(true)
    expect(del.extension?.rowId).toBe(rowId)

    const preview = buildTableSheetElementWithRows({
      columns: cols,
      rows: [{ rowId, items: snapshotRowItemsForTable(engine) }],
      parentItemCode: 'ALLERGY_ROWS',
      includeActionColumn: false,
    })
    const ptr = preview.trList as Array<{ tdList: unknown[] }>
    expect(ptr[0]!.tdList).toHaveLength(cols.length)
    expect(ptr[1]!.tdList).toHaveLength(cols.length)
  })

  it('with rows places control conceptId = tempCode', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(childConfig)
    const rowId = newRecordId()
    await engine.createData('ALLERGY', 'P1', null)
    engine.getSheet()!.record.id = rowId
    assignTempCodesForRow(engine, rowId)
    const cols = tableSheetColumnsFromConfig(childConfig)
    const el = buildTableSheetElementWithRows({
      columns: cols,
      rows: [{ rowId, items: snapshotRowItemsForTable(engine) }],
      includeActionColumn: false,
    })
    const trList = el.trList as Array<{
      tdList: Array<{ value: Array<{ type?: string; control?: { conceptId?: string } }> }>
    }>
    expect(trList).toHaveLength(2)
    const drugTemp = engine.getSheet()!.getItem('DRUG')!.tempCode
    const ctrl = trList[1]!.tdList[0]!.value.find((v) => v.type === 'control')
    expect(ctrl?.control?.conceptId).toBe(drugTemp)
  })

  it('ts_* is table temp; other prefixes are not', () => {
    expect(isTableSheetTempConceptId('ts_row1_DRUG_abc')).toBe(true)
    expect(isTableSheetTempConceptId('NOTE')).toBe(false)
  })
})

describe('alignment ignores table temp conceptIds', () => {
  it('temp codes are not orphans', () => {
    const r = assertCeConceptAlignment(
      parentConfig,
      [
        { conceptId: 'NOTE', type: 'text' },
        { conceptId: 'ts_row1_DRUG_abc', type: 'text' },
      ],
      {
        document: {
          main: [
            {
              type: 'table',
              extension: { parentItemCode: 'ALLERGY_ROWS', childSheetCode: 'ALLERGY' },
              trList: [],
            },
          ],
        },
      },
    )
    expect(r.matched).toContain('NOTE')
    expect(r.matched).toContain('ALLERGY_ROWS')
    expect(r.orphanInCe).not.toContain('ts_row1_DRUG_abc')
    expect(r.missingInCe).not.toContain('ALLERGY_ROWS')
  })
})

describe('loadTableSheetSession (host dataSource)', () => {
  it('loads config and records itself; missing id creates local row', async () => {
    const storedId = newRecordId()
    const localOnlyId = newRecordId()
    let loadConfigCalls = 0
    let loadRecordsCalls = 0

    const dataSource: TableSheetDataSource = {
      async loadConfig(code, ctx) {
        loadConfigCalls += 1
        expect(code).toBe('ALLERGY')
        expect(ctx.parentItemCode).toBe('ALLERGY_ROWS')
        expect(ctx.childSheetCode).toBe('ALLERGY')
        return childConfig
      },
      async loadRecords(ids, ctx) {
        loadRecordsCalls += 1
        expect(ids).toEqual([storedId, localOnlyId])
        expect(ctx.parentSheetCode).toBe('ADM')
        return [
          {
            record: {
              id: storedId,
              sheetCode: 'ALLERGY',
              status: 1,
              score: 0,
            },
            details: { DRUG: { value: 'asa', text: '阿司匹林' } },
          },
          null,
        ]
      },
    }

    const parent = new SheetEngine({ tableSheet: dataSource })
    parent.loadConfig(parentConfig)
    await parent.createData('ADM', 'P1', 'V1')
    await parent.setFieldValue(
      'ALLERGY_ROWS',
      encodeSubSheetIds([storedId, localOnlyId]),
      null,
    )
    const item = parent.getItem('ALLERGY_ROWS')!
    const session = await loadTableSheetSession({
      parentItem: item,
      parentSheetCode: 'ADM',
      dataSource,
      patientId: 'P1',
      visitId: 'V1',
      externalParams: { CureNo: 'C1' },
    })

    expect(loadConfigCalls).toBe(1)
    expect(loadRecordsCalls).toBe(1)
    expect(session.rows).toHaveLength(2)
    expect(session.rows[0]!.fromStore).toBe(true)
    expect(session.rows[0]!.engine.getFieldValue('DRUG')?.value).toBe('asa')
    expect(session.rows[0]!.engine.getSheet()!.getItem('DRUG')!.tempCode).toMatch(/^ts_/)
    expect(session.rows[1]!.fromStore).toBe(false)
    expect(session.rows[1]!.rowId).toBe(localOnlyId)
    expect(parent.getTableSheetDataSource()).toBe(dataSource)
  })

  it('preloadRows hit by id: no host loadRecords, values from preload (preview snapshot)', async () => {
    const idA = newRecordId()
    const idB = newRecordId()
    let loadRecordsCalls = 0
    const dataSource: TableSheetDataSource = {
      async loadConfig() {
        return childConfig
      },
      async loadRecords() {
        loadRecordsCalls += 1
        return []
      },
    }
    const parent = new SheetEngine({ tableSheet: dataSource })
    parent.loadConfig(parentConfig)
    await parent.createData('ADM', 'P1', 'V1')
    await parent.setFieldValue('ALLERGY_ROWS', encodeSubSheetIds([idA, idB]), null)

    const session = await loadTableSheetSession({
      parentItem: parent.getItem('ALLERGY_ROWS')!,
      parentSheetCode: 'ADM',
      dataSource,
      patientId: 'P1',
      visitId: 'V1',
      preloadRows: [
        {
          record: { id: idA, sheetCode: 'ALLERGY', status: 1, score: 0 },
          details: { DRUG: { value: 'penicillin', text: '青霉素' } },
        },
        {
          record: { id: idB, sheetCode: 'ALLERGY', status: 1, score: 0 },
          details: { DRUG: { value: 'asa', text: '阿司匹林' } },
        },
      ],
    })

    expect(loadRecordsCalls).toBe(0)
    expect(session.rows.map((r) => r.rowId)).toEqual([idA, idB])
    expect(session.rows[0]!.engine.getFieldValue('DRUG')?.value).toBe('penicillin')
    expect(session.rows[1]!.engine.getFieldValue('DRUG')?.value).toBe('asa')
    expect(session.rows[0]!.fromStore).toBe(true)
    expect(session.rows[0]!.engine.getSheet()!.getItem('DRUG')!.tempCode).toMatch(/^ts_/)
  })

  it('preloadRows partial hit: only missing ids requested from host', async () => {
    const cachedId = newRecordId()
    const remoteId = newRecordId()
    const askedIds: string[][] = []
    const dataSource: TableSheetDataSource = {
      async loadConfig() {
        return childConfig
      },
      async loadRecords(ids) {
        askedIds.push([...ids])
        return ids.map((id) =>
          id === remoteId
            ? {
                record: { id, sheetCode: 'ALLERGY', status: 2, score: 0 },
                details: { DRUG: { value: 'remote', text: '库值' } },
              }
            : null,
        )
      },
    }
    const parent = new SheetEngine({ tableSheet: dataSource })
    parent.loadConfig(parentConfig)
    await parent.createData('ADM', 'P1', 'V1')
    await parent.setFieldValue('ALLERGY_ROWS', encodeSubSheetIds([cachedId, remoteId]), null)

    const session = await loadTableSheetSession({
      parentItem: parent.getItem('ALLERGY_ROWS')!,
      parentSheetCode: 'ADM',
      dataSource,
      preloadRows: [
        {
          record: { id: cachedId, sheetCode: 'ALLERGY', status: 1, score: 0 },
          details: { DRUG: { value: 'local', text: '当前填写值' } },
        },
      ],
    })

    expect(askedIds).toEqual([[remoteId]])
    expect(session.rows[0]!.engine.getFieldValue('DRUG')?.value).toBe('local')
    expect(session.rows[1]!.engine.getFieldValue('DRUG')?.value).toBe('remote')
    expect(session.rows[1]!.fromStore).toBe(true)
  })

  it('createTableSheetRow allocates local id without host load', async () => {
    const row = await createTableSheetRow({
      config: childConfig,
      patientId: 'P1',
    })
    expect(row.fromStore).toBe(false)
    expect(row.rowId).toMatch(/^[0-9a-f]{32}$/)
    expect(row.engine.getSheet()!.record.id).toBe(row.rowId)
  })
})
