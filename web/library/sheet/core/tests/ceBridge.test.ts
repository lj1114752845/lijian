import { describe, expect, it, vi } from 'vitest'

import {
  assertCeConceptAlignment,
  buildInsertPayloadForItem,
  CeSheetBridge,
  ceDateFormatForControlType,
  cePayloadToFieldTriple,
  fieldTripleToCeUpdate,
  normalizeCeAdditionalText,
  sheetControlToCeType,
} from '../src/ce'
import { SheetItemOption } from '../src/entities/meta/SheetItemOption'

describe('ce mapping', () => {
  it('maps bindable sheet types to ce types', () => {
    expect(sheetControlToCeType('Text')).toBe('text')
    expect(sheetControlToCeType('Select')).toBe('select')
    expect(sheetControlToCeType('Radio')).toBe('radio')
    expect(sheetControlToCeType('Date')).toBe('date')
    expect(sheetControlToCeType('DateTime')).toBe('date')
    expect(sheetControlToCeType('Time')).toBe('date')
    expect(sheetControlToCeType('Number')).toBe('text')
    expect(sheetControlToCeType('DataSource')).toBeNull()
  })

  it('maps Date* to CE dateFormat', () => {
    expect(ceDateFormatForControlType('Date')).toBe('yyyy-MM-dd')
    expect(ceDateFormatForControlType('DateTime')).toBe('yyyy-MM-dd HH:mm:ss')
    expect(ceDateFormatForControlType('Time')).toBe('HH:mm:ss')
    expect(
      buildInsertPayloadForItem({
        code: 't',
        caption: '时点',
        controlType: 'DateTime',
      })?.dateFormat,
    ).toBe('yyyy-MM-dd HH:mm:ss')
  })

  it('builds insert payload from item', () => {
    const p = buildInsertPayloadForItem({
      code: 'gender',
      caption: '性别',
      controlType: 'Radio',
      options: [
        { value: 'M', text: '男' },
        { value: 'F', text: '女' },
      ],
    })
    expect(p).toEqual({
      type: 'radio',
      conceptId: 'gender',
      placeholder: '占位:性别',
      fillPlaceholder: '请输入',
      valueSets: [
        { code: 'M', value: '男' },
        { code: 'F', value: '女' },
      ],
      underline: true,
      flexDirection: 'row',
      preText: '性别：',
    })
    expect(
      buildInsertPayloadForItem({
        code: 'gender',
        caption: '性别',
        controlType: 'Radio',
        disabled: true,
        required: true,
      }),
    ).toMatchObject({
      placeholder: '占位:性别',
      prefix: '*{',
      disabled: true,
      preText: '性别：',
    })
  })

  it('prefers code when mapping CE → sheet', () => {
    expect(cePayloadToFieldTriple({ code: 'M', value: '男' })).toEqual({
      value: 'M',
      text: '男',
    })
  })

  it('maps sheet → CE choice with code as value (CE API)', () => {
    expect(fieldTripleToCeUpdate('g', { value: 'M', text: '男' }, true)).toEqual({
      conceptId: 'g',
      value: 'M',
    })
  })

  it('normalizeCeAdditionalText clears note when leaving allowAdditional', () => {
    const opts = [
      new SheetItemOption({ value: '01', text: '头痛', allowAdditional: 0 }),
      new SheetItemOption({ value: '99', text: '其他', allowAdditional: 1 }),
    ]
    expect(normalizeCeAdditionalText('Select', opts, '99', '过敏史')).toBe('过敏史')
    expect(normalizeCeAdditionalText('Select', opts, '01', '过敏史')).toBeNull()
    expect(normalizeCeAdditionalText('Text', opts, 'x', '残留')).toBeNull()
  })
})

describe('assertCeConceptAlignment', () => {
  it('reports orphan and missing', () => {
    const r = assertCeConceptAlignment(
      {
        code: 'T',
        name: 't',
        items: [
          { code: 'a', caption: 'A', controlType: 'Text' },
          { code: 'ds', caption: 'DS', controlType: 'DataSource' },
        ],
      },
      [{ conceptId: 'a' }, { conceptId: 'ghost' }, { conceptId: '' }],
    )
    expect(r.matched).toEqual(['a'])
    expect(r.orphanInCe).toEqual(['ghost'])
    expect(r.missingInCe).toEqual([])
  })
})

describe('CeSheetBridge', () => {
  it('CE content → setFieldValue; pushField after receive', async () => {
    const setFieldValue = vi.fn(async () => {})
    const setControlValues = vi.fn()
    const engine = {
      subscribe: (listener: { onFieldChange?: (c: string) => void }) => {
        ;(engine as { _l?: typeof listener })._l = listener
        return () => {}
      },
      getItem: (code: string) =>
        code === 'name' ? { code: 'name', controlType: 'Text' } : null,
      getFieldValue: () => ({ value: null, text: null, additionalText: null }),
      getFieldState: () => ({
        data: { value: 'x', text: 'x', additionalText: null, score: 0 },
        ui: { visible: 1, required: 0, isReadonly: 0, disabled: 0, style: null },
        options: [],
        errors: [],
      }),
      getItems: () => [{ code: 'name', controlType: 'Text' }],
      setFieldValue,
    }
    let contentHandler: ((p: { conceptId?: string; value?: string | null }) => void) | undefined
    const editor = {
      getControlList: () => [],
      getControlByConceptId: () => null,
      setControlValues,
      setControlProperties: vi.fn(),
      insertControl: vi.fn(),
      setReadonly: vi.fn(),
      onControlContentChange: (h: (p: { conceptId?: string; value?: string | null }) => void) => {
        contentHandler = h
        return () => {
          contentHandler = undefined
        }
      },
      onControlFocus: () => () => {},
      getDocument: () => ({}),
      setDocument: vi.fn(),
      destroy: vi.fn(),
    }

    const bridge = new CeSheetBridge(engine as never, editor as never)
    bridge.bind()
    expect(contentHandler).toBeTypeOf('function')
    contentHandler!({ conceptId: 'name', value: '张三' })
    await Promise.resolve()
    expect(setFieldValue).toHaveBeenCalledWith('name', '张三', '张三', null)

    setControlValues.mockClear()
    bridge.pushField('name')
    expect(setControlValues).toHaveBeenCalled()
  })

  it('strips underline when readonly/disabled; restores design underline when editable', () => {
    const setControlProperties = vi.fn()
    let readonly = 1
    const engine = {
      subscribe: () => () => {},
      getItem: (code: string) =>
        code === 'name' ? { code: 'name', controlType: 'Text', unit: '', placeholder: '' } : null,
      getFieldState: () => ({
        data: { value: '张三', text: '张三', additionalText: null, score: 0 },
        ui: {
          visible: 1,
          required: 0,
          isReadonly: readonly,
          disabled: 0,
          style: null,
        },
        options: [],
        errors: [],
      }),
      getItems: () => [{ code: 'name', controlType: 'Text' }],
      setFieldValue: vi.fn(),
    }
    const editor = {
      getControlList: () => [],
      getControlByConceptId: () => ({ conceptId: 'name', underline: true }),
      setControlValues: vi.fn(),
      setControlProperties,
      insertControl: vi.fn(),
      setEditorMode: vi.fn(),
      setReadonly: vi.fn(),
      onControlContentChange: () => () => {},
      onControlFocus: () => () => {},
      getDocument: () => ({}),
      setDocument: vi.fn(),
      destroy: vi.fn(),
    }

    const bridge = new CeSheetBridge(engine as never, editor as never)
    bridge.bind()
    bridge.pushAll()

    const disabledCall = setControlProperties.mock.calls.find((c) => {
      const u = c[0]?.[0]
      return u?.properties?.disabled === true
    })
    expect(disabledCall?.[0]?.[0]?.properties).toMatchObject({
      disabled: true,
      underline: false,
      highlight: '#EEF1F5',
    })
    // 值写在只读锁定之前：最后一次 setControlValues 应早于带 disabled:true 的 setControlProperties
    expect(editor.setControlValues).toHaveBeenCalled()
    const valueCallIdx = (editor.setControlValues as ReturnType<typeof vi.fn>).mock.calls.length - 1
    const lockCallIdx = setControlProperties.mock.calls.findIndex((c) => {
      const u = c[0]?.[0]
      return u?.properties?.disabled === true
    })
    const valueOrd = (editor.setControlValues as ReturnType<typeof vi.fn>).mock
      .invocationCallOrder[valueCallIdx]
    const lockOrd = setControlProperties.mock.invocationCallOrder[lockCallIdx]
    expect(valueOrd).toBeLessThan(lockOrd)

    setControlProperties.mockClear()
    readonly = 0
    bridge.pushAll()
    const enabledCall = setControlProperties.mock.calls.find((c) => {
      const u = c[0]?.[0]
      return u?.properties?.disabled === false && u?.properties?.underline === true
    })
    expect(enabledCall?.[0]?.[0]?.properties).toMatchObject({
      disabled: false,
      underline: true,
      highlight: null,
    })
  })

  it('previewPresentation: no highlight and clears placeholder', () => {
    const setControlProperties = vi.fn()
    const engine = {
      subscribe: () => () => {},
      getItem: (code: string) =>
        code === 'name' ? { code: 'name', controlType: 'Text', unit: '', placeholder: '' } : null,
      getFieldState: () => ({
        data: { value: '', text: '', additionalText: null, score: 0 },
        ui: { visible: 1, required: 0, isReadonly: 1, disabled: 1, style: null },
        options: [],
        errors: [],
      }),
      getItems: () => [{ code: 'name', controlType: 'Text' }],
      setFieldValue: vi.fn(),
    }
    const editor = {
      getControlList: () => [],
      getControlByConceptId: () => ({ conceptId: 'name', underline: true }),
      setControlValues: vi.fn(),
      setControlProperties,
      insertControl: vi.fn(),
      setEditorMode: vi.fn(),
      setReadonly: vi.fn(),
      onControlContentChange: () => () => {},
      onControlFocus: () => () => {},
      getDocument: () => ({}),
      setDocument: vi.fn(),
      destroy: vi.fn(),
    }
    const bridge = new CeSheetBridge(engine as never, editor as never, {
      previewPresentation: true,
    })
    bridge.bind()
    bridge.pushAll()
    const propsCalls = setControlProperties.mock.calls.flatMap((c) => c[0] as Array<{ properties?: Record<string, unknown> }>)
    expect(propsCalls.some((u) => u.properties?.placeholder === '')).toBe(true)
    expect(propsCalls.some((u) => u.properties?.disabled === true && u.properties?.highlight === null)).toBe(
      true,
    )
  })

  it('pushes required preText mark; preview hides it', () => {
    const setControlProperties = vi.fn()
    let required: 0 | 1 = 1
    let listener: { onRequiredChange?: (code: string, v: 0 | 1) => void } = {}
    const engine = {
      subscribe: (l: typeof listener) => {
        listener = l
        return () => {}
      },
      getItem: (code: string) =>
        code === 'name' ? { code: 'name', controlType: 'Text', unit: '', placeholder: '' } : null,
      getFieldState: () => ({
        data: { value: '', text: '', additionalText: null, score: 0 },
        ui: { visible: 1, required, isReadonly: 0, disabled: 0, style: null },
        options: [],
        errors: [],
      }),
      getItems: () => [{ code: 'name', controlType: 'Text' }],
      setFieldValue: vi.fn(),
    }
    const editor = {
      getControlList: () => [],
      getControlByConceptId: () => ({ conceptId: 'name', underline: true, preText: '' }),
      setControlValues: vi.fn(),
      setControlProperties,
      insertControl: vi.fn(),
      setEditorMode: vi.fn(),
      setReadonly: vi.fn(),
      onControlContentChange: () => () => {},
      onControlFocus: () => () => {},
      getDocument: () => ({}),
      setDocument: vi.fn(),
      destroy: vi.fn(),
    }

    const fill = new CeSheetBridge(engine as never, editor as never)
    fill.bind()
    fill.pushAll()
    expect(
      setControlProperties.mock.calls.some((c) =>
        (c[0] as Array<{ properties?: { prefix?: string } }>).some((u) => u.properties?.prefix === '*'),
      ),
    ).toBe(true)

    setControlProperties.mockClear()
    required = 0
    listener.onRequiredChange?.('name', 0)
    expect(
      setControlProperties.mock.calls.some((c) =>
        (c[0] as Array<{ properties?: { prefix?: string } }>).some(
          (u) => u.properties?.prefix === '\u2060',
        ),
      ),
    ).toBe(true)

    setControlProperties.mockClear()
    required = 1
    const preview = new CeSheetBridge(engine as never, editor as never, {
      previewPresentation: true,
    })
    preview.bind()
    preview.pushAll()
    expect(
      setControlProperties.mock.calls.some((c) =>
        (c[0] as Array<{ properties?: { prefix?: string } }>).some((u) => u.properties?.prefix === '*'),
      ),
    ).toBe(false)
  })

  it('pushField unlocks before write when readonly', () => {
    const setControlProperties = vi.fn()
    const setControlValues = vi.fn()
    const engine = {
      subscribe: () => () => {},
      getItem: (code: string) =>
        code === 'ageBand'
          ? { code: 'ageBand', controlType: 'Select', unit: '', placeholder: '' }
          : null,
      getFieldState: () => ({
        data: { value: 'gte75', text: '≥75岁', additionalText: null, score: 2 },
        ui: { visible: 1, required: 0, isReadonly: 1, disabled: 0, style: null },
        options: [],
        errors: [],
      }),
      getItems: () => [{ code: 'ageBand', controlType: 'Select' }],
      setFieldValue: vi.fn(),
    }
    const editor = {
      getControlList: () => [],
      getControlByConceptId: () => ({ conceptId: 'ageBand', underline: true }),
      setControlValues,
      setControlProperties,
      insertControl: vi.fn(),
      setEditorMode: vi.fn(),
      setReadonly: vi.fn(),
      onControlContentChange: () => () => {},
      onControlFocus: () => () => {},
      getDocument: () => ({}),
      setDocument: vi.fn(),
      destroy: vi.fn(),
    }
    const bridge = new CeSheetBridge(engine as never, editor as never)
    bridge.bind()
    bridge.pushField('ageBand')
    expect(setControlProperties.mock.calls.some((c) => c[0]?.[0]?.properties?.disabled === false)).toBe(
      true,
    )
    expect(setControlValues).toHaveBeenCalledWith([
      { conceptId: 'ageBand', value: 'gte75' },
    ])
    expect(setControlProperties.mock.calls.some((c) => c[0]?.[0]?.properties?.disabled === true)).toBe(
      true,
    )
  })

  it('pushAll unlocks all bindable controls before writing values', () => {
    const setControlProperties = vi.fn()
    const setControlValues = vi.fn()
    const engine = {
      subscribe: () => () => {},
      getItem: (code: string) =>
        code === 'admitDate'
          ? { code: 'admitDate', controlType: 'Date', unit: '', placeholder: '' }
          : null,
      getFieldState: () => ({
        data: { value: '2026-09-01', text: '2026-09-01', additionalText: null, score: 0 },
        ui: { visible: 1, required: 0, isReadonly: 1, disabled: 0, style: null },
        options: [],
        errors: [],
      }),
      getItems: () => [{ code: 'admitDate', controlType: 'Date' }],
      setFieldValue: vi.fn(),
    }
    const editor = {
      getControlList: () => [],
      getControlByConceptId: () => ({
        conceptId: 'admitDate',
        underline: true,
        disabled: true,
      }),
      setControlValues,
      setControlProperties,
      insertControl: vi.fn(),
      setEditorMode: vi.fn(),
      setReadonly: vi.fn(),
      onControlContentChange: () => () => {},
      onControlFocus: () => () => {},
      getDocument: () => ({}),
      setDocument: vi.fn(),
      destroy: vi.fn(),
    }
    const bridge = new CeSheetBridge(engine as never, editor as never)
    bridge.bind()
    bridge.pushAll()
    const unlockIdx = setControlProperties.mock.calls.findIndex((c) =>
      (c[0] as Array<{ properties?: { disabled?: boolean } }>).some(
        (u) => u.properties?.disabled === false,
      ),
    )
    expect(unlockIdx).toBeGreaterThanOrEqual(0)
    expect(setControlValues).toHaveBeenCalled()
    const unlockOrd = setControlProperties.mock.invocationCallOrder[unlockIdx]
    const valueOrd = setControlValues.mock.invocationCallOrder[0]
    expect(unlockOrd).toBeLessThan(valueOrd)
  })
})
