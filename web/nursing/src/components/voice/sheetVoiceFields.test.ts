import { describe, expect, it } from 'vitest'
import type { ControlType, SheetConfigData, SheetItemData } from '@sheet/core'
import {
  asrKeyFromCaption,
  asrKeyFromItem,
  buildVoiceReviewRows,
  collectSheetVoiceFields,
  prepareSheetVoiceInput,
  toAsrFieldRequests,
} from './sheetVoiceFields'
import type { SheetVoiceFieldState } from './sheetVoiceFields'

function item(
  code: string,
  caption: string,
  controlType: ControlType,
  extProperties?: Record<string, unknown>,
): SheetItemData {
  return { code, caption, controlType, extProperties } as SheetItemData
}

function state(
  value: unknown,
  text?: unknown,
  ui?: SheetVoiceFieldState['ui'],
): SheetVoiceFieldState {
  return { data: { value, text }, ui }
}

describe('asrKeyFromCaption', () => {
  it('去掉末尾的单位括号', () => {
    expect(asrKeyFromCaption('体温(℃)')).toBe('体温')
    expect(asrKeyFromCaption('身高（cm）')).toBe('身高')
    expect(asrKeyFromCaption(' 中心静脉压（mmhg） ')).toBe('中心静脉压')
    expect(asrKeyFromCaption('疼痛(0–10)')).toBe('疼痛')
  })

  it('保留没有单位括号的标题', () => {
    expect(asrKeyFromCaption('意识')).toBe('意识')
    expect(asrKeyFromCaption('体温(入院时)偏高')).toBe('体温(入院时)偏高')
  })
})

describe('asrKeyFromItem', () => {
  it('优先使用配置的 AsrKey', () => {
    expect(asrKeyFromItem(item('PAIN', '疼痛(0–10)', 'Number', { AsrKey: ' 疼痛评分 ' }))).toBe(
      '疼痛评分',
    )
  })

  it('AsrKey 为空时回退到标题去括号', () => {
    expect(asrKeyFromItem(item('TEMP', '体温(℃)', 'Number', { AsrKey: '  ' }))).toBe('体温')
    expect(asrKeyFromItem(item('TEMP', '体温(℃)', 'Number'))).toBe('体温')
  })
})

describe('collectSheetVoiceFields', () => {
  it('只收 Number、Text、Memo，并以标题作为 key', () => {
    const fields = collectSheetVoiceFields([
      item('TEMP', '体温(℃)', 'Number'),
      item('OBSERVE', '观察', 'Memo'),
      item('NOTE', '备注', 'Text'),
      item('SHIFT', '班次', 'Select'),
      item('REC_TIME', '记录时间', 'DateTime'),
    ])

    expect(fields.map((field) => [field.code, field.key, field.type])).toEqual([
      ['TEMP', '体温', 'number'],
      ['OBSERVE', '观察', 'text'],
      ['NOTE', '备注', 'text'],
    ])
  })

  it('优先使用项上配置的 AsrKey', () => {
    const fields = collectSheetVoiceFields([
      item('PAIN', '疼痛(0–10)', 'Number', { AsrKey: '疼痛' }),
      item('TEMP', '体温(℃)', 'Number'),
    ])

    expect(fields.map((field) => [field.code, field.key])).toEqual([
      ['PAIN', '疼痛'],
      ['TEMP', '体温'],
    ])
  })

  it('没有数字或文本输入项时返回空列表', () => {
    const fields = collectSheetVoiceFields([
      item('SHIFT', '班次', 'Select'),
      item('REC_TIME', '记录时间', 'DateTime'),
      item('FLAG', '标记', 'Checkbox'),
    ])
    expect(fields).toEqual([])
  })

  it('排除隐藏、只读和重复 key 的项', () => {
    const fields = collectSheetVoiceFields([
      item('A', '体温(℃)', 'Number', { Hide: true }),
      item('B', '脉搏(次/分)', 'Number', { ReadOnly: true }),
      item('C', '呼吸(次/分)', 'Number'),
      item('D', '呼吸（次/分）', 'Number'),
      item('E', '', 'Text'),
    ])

    expect(fields.map((field) => field.code)).toEqual(['C'])
  })

  it('接受文书配置对象，并支持运行态可用性过滤', () => {
    const config = {
      items: [
        item('TEMP', '体温(℃)', 'Number'),
        item('PULSE', '脉搏(次/分)', 'Number'),
      ],
    } as Pick<SheetConfigData, 'items'>

    const fields = collectSheetVoiceFields(config, {
      isAvailable: (field) => field.code !== 'PULSE',
    })

    expect(fields.map((field) => field.code)).toEqual(['TEMP'])
  })
})

describe('prepareSheetVoiceInput', () => {
  it('抽出运行态可用字段与当前值', () => {
    const config = {
      items: [
        item('TEMP', '体温(℃)', 'Number'),
        item('PULSE', '脉搏(次/分)', 'Number'),
        item('NOTE', '备注', 'Text'),
        item('HIDDEN', '隐藏项', 'Number'),
        item('READONLY', '只读项', 'Number'),
        item('DISABLED', '禁用项', 'Number'),
      ],
    } as Pick<SheetConfigData, 'items'>
    const states: Record<string, SheetVoiceFieldState> = {
      TEMP: state(36.5),
      PULSE: state(null, '80'),
      NOTE: state(null, '已填写备注'),
      HIDDEN: state(1, undefined, { visible: 0 }),
      READONLY: state(2, undefined, { isReadonly: 1 }),
      DISABLED: state(3, undefined, { disabled: 1 }),
    }

    const payload = prepareSheetVoiceInput(config, {
      getFieldState: (code) => states[code],
    })

    expect(payload.fields.map((field) => field.code)).toEqual(['TEMP', 'PULSE', 'NOTE'])
    expect(payload.currentValues).toEqual({
      TEMP: '36.5',
      PULSE: '80',
      NOTE: '已填写备注',
    })
  })

  it('不传引擎时只按静态配置过滤，且不读取当前值', () => {
    const payload = prepareSheetVoiceInput([
      item('TEMP', '体温(℃)', 'Number'),
      item('HIDDEN', '隐藏项', 'Number', { Hide: 1 }),
    ])

    expect(payload.fields.map((field) => field.code)).toEqual(['TEMP'])
    expect(payload.currentValues).toEqual({})
  })
})

describe('toAsrFieldRequests', () => {
  it('未配置 AsrMin/AsrMax 时只提交 key 与 type', () => {
    const fields = collectSheetVoiceFields([item('TEMP', '体温(℃)', 'Number')])
    expect(toAsrFieldRequests(fields)).toEqual([{ key: '体温', type: 'number' }])
  })

  it('文书项配置 AsrMin/AsrMax 时一并提交', () => {
    const fields = collectSheetVoiceFields([
      item('TEMP', '体温(℃)', 'Number', { AsrMin: 30, AsrMax: 45 }),
    ])
    expect(toAsrFieldRequests(fields)).toEqual([{ key: '体温', type: 'number', min: 30, max: 45 }])
  })
})

describe('buildVoiceReviewRows', () => {
  it('回填识别值并标记缺失与越界', () => {
    const fields = collectSheetVoiceFields([
      item('TEMP', '体温(℃)', 'Number'),
      item('PULSE', '脉搏(次/分)', 'Number'),
      item('OBSERVE', '观察', 'Memo'),
    ])
    const rows = buildVoiceReviewRows(fields, {
      text: '体温37.2，脉搏200',
      values: { 体温: 37.2, 脉搏: 200, 观察: null },
      outOfRange: ['脉搏'],
      missing: ['观察'],
      costMs: 120,
      audioMs: 3000,
    })

    expect(rows.map((row) => [row.key, row.value, row.missing, row.outOfRange])).toEqual([
      ['体温', '37.2', false, false],
      ['脉搏', '200', false, true],
      ['观察', '', true, false],
    ])
  })

  it('保留已有值，识别到新值则覆盖', () => {
    const fields = collectSheetVoiceFields([
      item('TEMP', '体温(℃)', 'Number'),
      item('PULSE', '脉搏(次/分)', 'Number'),
      item('OBSERVE', '观察', 'Memo'),
    ])
    const rows = buildVoiceReviewRows(
      fields,
      {
        text: '体温37.2',
        values: { 体温: 37.2, 脉搏: null, 观察: null },
        outOfRange: [],
        missing: ['脉搏', '观察'],
        costMs: 100,
        audioMs: 2000,
      },
      new Map([
        ['TEMP', '36.5'],
        ['PULSE', '70'],
        ['OBSERVE', '已填写观察'],
      ]),
    )

    expect(rows.map((row) => [row.key, row.value, row.missing])).toEqual([
      ['体温', '37.2', false],
      ['脉搏', '70', false],
      ['观察', '已填写观察', false],
    ])
  })

  it('文本识别值按字符串回填', () => {
    const fields = collectSheetVoiceFields([
      item('TEMP', '体温(℃)', 'Number'),
      item('OBSERVE', '观察', 'Memo'),
    ])
    const rows = buildVoiceReviewRows(fields, {
      text: '体温37.2，观察病人病情稳定',
      values: { 体温: 37.2, 观察: '病人病情稳定' },
      outOfRange: [],
      missing: [],
      costMs: 100,
      audioMs: 2000,
    })

    expect(rows.map((row) => [row.key, row.value, row.missing])).toEqual([
      ['体温', '37.2', false],
      ['观察', '病人病情稳定', false],
    ])
  })

  it('空白值不标记 missing，除非服务端明确返回', () => {
    const fields = collectSheetVoiceFields([item('TEMP', '体温(℃)', 'Number')])
    const rows = buildVoiceReviewRows(fields, {
      text: '',
      values: { 体温: null },
      outOfRange: [],
      missing: [],
      costMs: 0,
      audioMs: 0,
    })
    expect(rows[0].missing).toBe(false)
  })
})
