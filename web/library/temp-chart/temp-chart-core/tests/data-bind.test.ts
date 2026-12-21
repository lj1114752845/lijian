import { describe, expect, it } from 'vitest'
import {
  createDefaultLayoutStructure,
  editableFieldsForType,
  isLayoutContainerType,
  readVitalSlotNumber,
  resolveChartFieldBind,
  resolvePainBind,
  resolveRespirationBind,
  resolveVisibleTableRows,
  resolveDayCellParts,
  type ITemperatureChartData,
} from '../src'
import { DEFAULT_DATA } from '../src/constant'

describe('dataBind', () => {
  it('layout containers do not expose field binds', () => {
    for (const t of ['page', 'vstack', 'hstack', 'vitalSection']) {
      expect(isLayoutContainerType(t)).toBe(true)
      const keys = editableFieldsForType(t).map((f) => f.key)
      expect(keys).not.toContain('field')
      expect(keys).not.toContain('bind')
      expect(keys).not.toContain('slotField')
    }
  })

  it('leaf blocks expose data source binds', () => {
    expect(
      editableFieldsForType('title').some((f) => f.key === 'field'),
    ).toBe(true)
    expect(
      editableFieldsForType('labelText').some((f) => f.key === 'field'),
    ).toBe(true)
    expect(
      editableFieldsForType('table').some((f) => f.key === 'rowHeight'),
    ).toBe(true)
    expect(
      editableFieldsForType('tableRow').map((f) => f.key),
    ).toEqual(
      expect.arrayContaining(['label', 'role', 'bind', 'heightMul']),
    )
    expect(
      editableFieldsForType('chart').some((f) => f.key === 'tempField'),
    ).toBe(true)
    expect(
      editableFieldsForType('respiration').some((f) => f.key === 'slotField'),
    ).toBe(true)
  })

  it('resolves chart / band field defaults', () => {
    expect(resolveChartFieldBind(null).tempField).toBe('temperature')
    expect(resolveRespirationBind(null).slotField).toBe('respiration')
    expect(resolvePainBind({ slotField: 'pulse' }).slotField).toBe('pulse')
  })

  it('reads vital slot by bound field name', () => {
    const record = {
      dayIndex: 0,
      slot: 0,
      temperature: 37.2,
      pulse: 88,
      respiration: 20,
    }
    expect(readVitalSlotNumber(record, 'temperature')).toBe(37.2)
    expect(readVitalSlotNumber(record, 'pulse')).toBe(88)
    expect(readVitalSlotNumber(record, 'missing')).toBeUndefined()
  })
})

describe('sheetTable', () => {
  it('default tree tables expose row children', () => {
    const tree = createDefaultLayoutStructure()
    const meta = tree.children!.find((c) => c.id === 'dayMetaHeader')!
    const bottom = tree.children!.find((c) => c.id === 'bottomTable')!
    expect(meta.type).toBe('table')
    expect(bottom.type).toBe('table')
    expect(meta.children!.every((c) => c.type === 'tableRow')).toBe(true)
    expect(bottom.children!.some((c) => c.props?.heightMul === 2)).toBe(true)
  })

  it('keeps surgery row even when surgeryDate key absent', () => {
    const tree = createDefaultLayoutStructure()
    const meta = tree.children!.find((c) => c.id === 'dayMetaHeader')!
    const { surgeryDate: _omit, ...rest } = DEFAULT_DATA
    const dataNoKey = rest as ITemperatureChartData
    expect(resolveVisibleTableRows(meta, dataNoKey).map((r) => r.role)).toEqual([
      'date',
      'hospitalDay',
      'surgeryDay',
    ])

    const dataEmpty: ITemperatureChartData = {
      ...DEFAULT_DATA,
      surgeryDate: '',
    }
    expect(resolveVisibleTableRows(meta, dataEmpty).map((r) => r.role)).toEqual([
      'date',
      'hospitalDay',
      'surgeryDay',
    ])
  })

  it('keeps all configured value rows even when bottom keys absent', () => {
    const tree = createDefaultLayoutStructure()
    const bottom = tree.children!.find((c) => c.id === 'bottomTable')!
    const rowCount = bottom.children!.filter((c) => c.type === 'tableRow').length

    const onlyStool: ITemperatureChartData = {
      ...DEFAULT_DATA,
      bottom: { stool: {} },
    }
    expect(resolveVisibleTableRows(bottom, onlyStool).length).toBe(rowCount)
    expect(resolveVisibleTableRows(bottom, onlyStool).map((r) => r.bind)).toContain(
      'stool',
    )

    const withEmptyBp: ITemperatureChartData = {
      ...DEFAULT_DATA,
      bottom: { stool: {}, bloodPressure: undefined as never },
    }
    expect(resolveVisibleTableRows(bottom, withEmptyBp).length).toBe(rowCount)
  })

  it('allergy heightMul doubles row height', () => {
    const tree = createDefaultLayoutStructure()
    const bottom = tree.children!.find((c) => c.id === 'bottomTable')!
    const rows = resolveVisibleTableRows(bottom, DEFAULT_DATA)
    const allergy = rows.find((r) => r.bind === 'allergy')!
    expect(allergy.heightMul).toBe(2)
    expect(allergy.height).toBe(44)
  })

  it('weekDates drives date / hospitalDay columns', () => {
    const data: ITemperatureChartData = {
      ...DEFAULT_DATA,
      patient: {
        ...DEFAULT_DATA.patient,
        admissionDate: '2026-09-24',
      },
      weekDates: [
        '2026-09-28',
        '2026-09-29',
        '2026-09-30',
        '2026-10-01',
        '2026-10-02',
        '2026-10-03',
        '2026-10-04',
      ],
    }
    expect(resolveDayCellParts(data, 'date', 'admissionDate')[0]).toEqual([
      '09-28',
    ])
    expect(resolveDayCellParts(data, 'date', 'admissionDate')[6]).toEqual([
      '10-04',
    ])
    // 入院 09-24 → 09-28 为住院第 5 日
    expect(resolveDayCellParts(data, 'hospitalDay', 'admissionDate')[0]).toEqual([
      '5',
    ])
  })

  it('always shows all configured table rows regardless of data', () => {
    const tree = createDefaultLayoutStructure()
    const bottom = tree.children!.find((c) => c.id === 'bottomTable')!
    const empty: ITemperatureChartData = {
      ...DEFAULT_DATA,
      bottom: {},
    }
    const rows = resolveVisibleTableRows(bottom, empty)
    expect(rows.length).toBe(
      bottom.children!.filter((c) => c.type === 'tableRow').length,
    )
    expect(rows.every((r) => r.height > 0)).toBe(true)
  })
})
