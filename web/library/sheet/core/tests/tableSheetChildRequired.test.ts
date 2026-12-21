import { describe, expect, it } from 'vitest'
import { SheetEngine } from '../src/engine/sheetEngine'
import { TableSheetHostRuntime } from '../src/tableSheet/hostRuntime'
import { createTableSheetRow } from '../src/tableSheet/load'
import type { SheetConfigData } from '../src/types/config'
import type { TableSheetDataSource } from '../src/types/adapters'

const childConfig: SheetConfigData = {
  code: 'CHILD',
  name: '子表',
  items: [
    {
      code: 'COL_A',
      caption: '列A',
      controlType: 'Text',
      sortOrder: 1,
      extProperties: { Required: 1 },
    },
    { code: 'COL_B', caption: '列B', controlType: 'Text', sortOrder: 2 },
  ],
}

const parentConfig: SheetConfigData = {
  code: 'PARENT',
  name: '父单',
  items: [
    {
      code: 'ROWS',
      caption: '内嵌表',
      controlType: 'TableSheet',
      sortOrder: 1,
      extProperties: { childSheetCode: 'CHILD' },
    },
  ],
}

describe('TableSheet 表内列必填', () => {
  it('父 validateAll 不拦列必填空', async () => {
    const parent = new SheetEngine()
    parent.loadConfig(parentConfig)
    await parent.createData('PARENT', 'P1', 'V1')
    const row = await createTableSheetRow({ config: childConfig, patientId: 'P1', visitId: 'V1' })
    await parent.setFieldValue('ROWS', row.rowId, null)
    expect((await parent.validateAll()).valid).toBe(true)
    expect((await row.engine.validateAll()).valid).toBe(false)
    expect((await row.engine.validateAll()).errors.COL_A?.length).toBeGreaterThan(0)
  })

  it('HostRuntime.validateChildren 拦住列必填空', async () => {
    const ds: TableSheetDataSource = {
      async loadConfig() {
        return childConfig
      },
      async loadRecords() {
        return []
      },
    }
    const parent = new SheetEngine({ tableSheet: ds })
    parent.loadConfig(parentConfig)
    await parent.createData('PARENT', 'P1', 'V1')
    const rt = new TableSheetHostRuntime(() => parent, ds, {
      patientId: 'P1',
      visitId: 'V1',
      includeAddRow: true,
    })
    await rt.mount(parentConfig)
    await rt.addRow('ROWS')
    const child = await rt.validateChildren()
    expect(child.valid).toBe(false)
    expect(Object.values(child.errors).flat().some((m) => m.includes('列A'))).toBe(true)

    const row = rt.sessionMap.ROWS!.rows[0]!
    await row.engine.setFieldValue('COL_A', 'x', 'x')
    expect((await rt.validateChildren()).valid).toBe(true)
  })
})
