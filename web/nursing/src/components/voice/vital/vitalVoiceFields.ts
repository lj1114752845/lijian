import type { VitalDayItem, VitalSignItem } from '../../../api/vitals'
import type { SheetVoiceField, SheetVoiceInput, SheetVoiceReviewRow } from '../sheetVoiceFields'
import { asrKeyFromCaption } from '../sheetVoiceFields'

/** 后端固定用 bp 存一对血压；语音侧也按这个 code 展开。 */
export const VITAL_CODE_BP = 'bp'

export type VitalVoiceScope = 'slot' | 'day'

export interface VitalSlotVoiceDraft {
  temperature?: number | null
  temperature2?: number | null
  pulse?: number | null
  respiration?: number | null
  heartRate?: number | null
  painScore?: number | null
  sbp?: number | null
  dbp?: number | null
}

export interface VitalDayVoiceDraft {
  values: Record<string, string>
}

export interface VitalVoiceSource {
  scope: VitalVoiceScope
  signItems: VitalSignItem[]
  dayItems: VitalDayItem[]
  chartEnabled: (code: string) => boolean
  slotEditable: boolean
  dayEditable: boolean
  slotForm: VitalSlotVoiceDraft
  extraForm: Record<string, string>
  dayForm: VitalDayVoiceDraft
  dayWidget: (item: VitalDayItem) => string
}

const SLOT_NUMBERS: Array<{
  code: string
  key: string
  caption: string
  field: keyof VitalSlotVoiceDraft
}> = [
  { code: 'temp', key: '体温', caption: '体温', field: 'temperature' },
  { code: 'pulse', key: '脉搏', caption: '脉搏', field: 'pulse' },
  { code: 'hr', key: '心率', caption: '心率', field: 'heartRate' },
  { code: 'resp', key: '呼吸', caption: '呼吸', field: 'respiration' },
  { code: 'pain', key: '疼痛', caption: '疼痛', field: 'painScore' },
]

function bound(raw: number | null | undefined): number | null {
  if (raw == null) return null
  const value = Number(raw)
  return Number.isFinite(value) ? value : null
}

function currentNumber(raw: number | null | undefined): string {
  return raw == null ? '' : String(raw)
}

function addField(
  fields: SheetVoiceField[],
  seen: Set<string>,
  field: SheetVoiceField,
  currentValues: Record<string, string>,
  current: string,
) {
  if (!field.key || seen.has(field.key)) return
  seen.add(field.key)
  fields.push(field)
  const value = current.trim()
  if (value) currentValues[field.code] = value
}

function signItemOf(items: VitalSignItem[], code: string): VitalSignItem | undefined {
  return items.find((item) => item.code.trim().toLowerCase() === code)
}

function numberField(
  code: string,
  key: string,
  caption: string,
  item: VitalSignItem | undefined,
): SheetVoiceField {
  return {
    code,
    key,
    caption,
    type: 'number',
    controlType: 'Number',
    min: bound(item?.valueMin),
    max: bound(item?.valueMax),
  }
}

/** 体温单配置 → 与文书相同的语音字段结构；scope 决定取体征档还是日项目。 */
export function prepareVitalVoiceInput(source: VitalVoiceSource): SheetVoiceInput {
  const fields: SheetVoiceField[] = []
  const currentValues: Record<string, string> = {}
  if (source.scope === 'slot') {
    prepareSlotFields(source, fields, currentValues)
  } else {
    prepareDayFields(source, fields, currentValues)
  }
  return { fields, currentValues }
}

function prepareSlotFields(
  source: VitalVoiceSource,
  fields: SheetVoiceField[],
  currentValues: Record<string, string>,
) {
  if (!source.slotEditable) return
  const seen = new Set<string>()
  const configured = source.signItems.length > 0

  for (const spec of SLOT_NUMBERS) {
    const item = signItemOf(source.signItems, spec.code)
    if (configured && (!item || !source.chartEnabled(spec.code))) continue
    const current = currentNumber(source.slotForm[spec.field])
    addField(
      fields,
      seen,
      numberField(spec.field, spec.key, item?.name?.trim() || spec.caption, item),
      currentValues,
      current,
    )
    if (spec.code === 'temp') {
      addField(
        fields,
        seen,
        numberField('temperature2', '复测体温', '复测体温', item),
        currentValues,
        currentNumber(source.slotForm.temperature2),
      )
    }
  }

  const bp = signItemOf(source.signItems, VITAL_CODE_BP)
  if (!configured || (bp && source.chartEnabled(VITAL_CODE_BP))) {
    const bpName = bp?.name?.trim() || '血压'
    addField(
      fields,
      seen,
      numberField('bp.sbp', '高压', `${bpName}高压`, bp),
      currentValues,
      currentNumber(source.slotForm.sbp),
    )
    addField(
      fields,
      seen,
      numberField('bp.dbp', '低压', `${bpName}低压`, bp),
      currentValues,
      currentNumber(source.slotForm.dbp),
    )
  }

  for (const item of source.signItems) {
    if (String(item.kind).toUpperCase() !== 'EXTRA') continue
    const key = asrKeyFromCaption(item.name)
    addField(
      fields,
      seen,
      numberField(`extra:${item.code}`, key, item.name, item),
      currentValues,
      source.extraForm[item.code] ?? '',
    )
  }
}

function prepareDayFields(
  source: VitalVoiceSource,
  fields: SheetVoiceField[],
  currentValues: Record<string, string>,
) {
  if (!source.dayEditable) return
  const seen = new Set<string>()
  for (const item of source.dayItems) {
    const key = asrKeyFromCaption(item.name)
    if (!key) continue
    const widget = String(source.dayWidget(item) || '').toUpperCase()
    const number = widget === 'NUMBER'
    addField(
      fields,
      seen,
      {
        code: `day:${item.code}`,
        key,
        caption: item.name,
        type: number ? 'number' : 'text',
        controlType: number ? 'Number' : 'Text',
        min: number ? bound(item.valueMin) : null,
        max: number ? bound(item.valueMax) : null,
      },
      currentValues,
      source.dayForm.values[item.code] ?? '',
    )
  }
}

export interface VitalVoiceApplyTarget {
  scope: VitalVoiceScope
  slotForm: VitalSlotVoiceDraft
  extraForm: Record<string, string>
  setDayValue: (code: string, value: string) => void
}

/** 回填到体温单现有草稿，不经过引擎；日项目走 setDayValue 保持原更新路径。 */
export function applyVitalVoiceRows(rows: SheetVoiceReviewRow[], target: VitalVoiceApplyTarget) {
  const patch: Partial<VitalSlotVoiceDraft> = {}
  for (const row of rows) {
    const value = row.value.trim()
    if (!value) continue
    if (target.scope === 'day') {
      if (row.code.startsWith('day:')) target.setDayValue(row.code.slice(4), value)
      continue
    }
    if (row.code.startsWith('extra:')) {
      target.extraForm[row.code.slice(6)] = value
      continue
    }
    const numeric = toNumber(value)
    if (numeric == null) continue
    switch (row.code) {
      case 'temperature':
        patch.temperature = numeric
        break
      case 'temperature2':
        patch.temperature2 = numeric
        break
      case 'pulse':
        patch.pulse = numeric
        break
      case 'heartRate':
        patch.heartRate = numeric
        break
      case 'respiration':
        patch.respiration = numeric
        break
      case 'painScore':
        patch.painScore = numeric
        break
      case 'bp.sbp':
        patch.sbp = numeric
        break
      case 'bp.dbp':
        patch.dbp = numeric
        break
    }
  }
  Object.assign(target.slotForm, patch)
}

function toNumber(raw: string): number | null {
  const value = Number(raw)
  return raw.trim() !== '' && Number.isFinite(value) ? value : null
}
