import { describe, expect, it } from 'vitest'
import type { VitalDayItem, VitalSignItem } from '../../../api/vitals'
import type { SheetVoiceReviewRow } from '../sheetVoiceFields'
import {
  applyVitalVoiceRows,
  prepareVitalVoiceInput,
  VITAL_CODE_BP,
  type VitalVoiceSource,
} from './vitalVoiceFields'

const signItems: VitalSignItem[] = [
  { code: 'temp', name: '体温', kind: 'CHART', unit: '℃', valueMin: 25, valueMax: 47, sortOrder: 10 },
  { code: 'pulse', name: '脉搏', kind: 'CHART', valueMin: 10, valueMax: 300, sortOrder: 20 },
  { code: VITAL_CODE_BP, name: '血压', kind: 'CHART', valueMin: 0, valueMax: 300, sortOrder: 50 },
  { code: 'etco2', name: '呼气末二氧化碳', kind: 'EXTRA', valueMin: 0, valueMax: 100, sortOrder: 70 },
]

const dayItems: VitalDayItem[] = [
  { code: 'weight', name: '体重', source: 'HAND', widget: 'NUMBER', unit: 'kg', valueMin: 0, valueMax: 500, sortOrder: 10 },
  { code: 'allergy', name: '过敏药', source: 'ALLERGY', widget: 'TEXT', chartKey: 'allergy', sortOrder: 80 },
]

function source(overrides: Partial<VitalVoiceSource> = {}): VitalVoiceSource {
  return {
    scope: 'slot',
    signItems,
    dayItems,
    chartEnabled: () => true,
    slotEditable: true,
    dayEditable: true,
    slotForm: { temperature: 36.5, pulse: 72, sbp: 120, dbp: 80 },
    extraForm: { etco2: '35' },
    dayForm: { values: { weight: '60' } },
    dayWidget: (item) => String(item.widget || ''),
    ...overrides,
  }
}

function reviewRow(code: string, value: string): SheetVoiceReviewRow {
  return {
    code,
    caption: code,
    key: code,
    type: 'number',
    controlType: 'Number',
    value,
    missing: false,
    outOfRange: false,
  }
}

describe('prepareVitalVoiceInput', () => {
  it('按体征配置生成语音字段，血压 code 展开为高压/低压', () => {
    const payload = prepareVitalVoiceInput(source())

    expect(payload.fields.map((field) => [field.code, field.key])).toEqual([
      ['temperature', '体温'],
      ['temperature2', '复测体温'],
      ['pulse', '脉搏'],
      ['bp.sbp', '高压'],
      ['bp.dbp', '低压'],
      ['extra:etco2', '呼气末二氧化碳'],
    ])
    expect(payload.fields.find((field) => field.code === 'bp.sbp')).toMatchObject({
      type: 'number',
      min: 0,
      max: 300,
    })
    expect(payload.currentValues).toMatchObject({
      temperature: '36.5',
      pulse: '72',
      'bp.sbp': '120',
      'bp.dbp': '80',
      'extra:etco2': '35',
    })
  })

  it('日项目按 NUMBER/TEXT 生成字段并带当前值', () => {
    const payload = prepareVitalVoiceInput(source({ scope: 'day' }))

    expect(payload.fields.map((field) => [field.code, field.key, field.type])).toEqual([
      ['day:weight', '体重', 'number'],
      ['day:allergy', '过敏药', 'text'],
    ])
    expect(payload.currentValues).toEqual({ 'day:weight': '60' })
  })

  it('血压按 code 识别，不依赖显示名称', () => {
    const payload = prepareVitalVoiceInput(
      source({
        signItems: [
          { code: VITAL_CODE_BP, name: '动脉血压', kind: 'CHART', sortOrder: 50 },
        ],
      }),
    )

    expect(payload.fields.map((field) => field.code)).toEqual(['bp.sbp', 'bp.dbp'])
    expect(payload.fields.map((field) => field.key)).toEqual(['高压', '低压'])
  })

  it('不可编辑时不生成字段', () => {
    expect(prepareVitalVoiceInput(source({ slotEditable: false })).fields).toEqual([])
  })
})

describe('applyVitalVoiceRows', () => {
  it('回填体征与附加项', () => {
    const slotForm = {}
    const extraForm: Record<string, string> = {}
    applyVitalVoiceRows(
      [reviewRow('temperature', '37.2'), reviewRow('bp.sbp', '130'), reviewRow('extra:etco2', '38')],
      { scope: 'slot', slotForm, extraForm, setDayValue: () => undefined },
    )

    expect(slotForm).toEqual({ temperature: 37.2, sbp: 130 })
    expect(extraForm).toEqual({ etco2: '38' })
  })

  it('非法数字不覆盖已有值', () => {
    const slotForm = { temperature: 36.5 }
    applyVitalVoiceRows(
      [reviewRow('temperature', '不是数字')],
      { scope: 'slot', slotForm, extraForm: {}, setDayValue: () => undefined },
    )

    expect(slotForm.temperature).toBe(36.5)
  })

  it('日项目走 setDayValue', () => {
    const values: Record<string, string> = {}
    applyVitalVoiceRows([reviewRow('day:weight', '61.5')], {
      scope: 'day',
      slotForm: {},
      extraForm: {},
      setDayValue: (code, value) => {
        values[code] = value
      },
    })

    expect(values).toEqual({ weight: '61.5' })
  })
})
