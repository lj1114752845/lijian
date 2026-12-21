import { isFlagOn, isNumberControlType, toFlag } from '@sheet/core'
import type { ControlType, SheetConfigData, SheetItemData } from '@sheet/core'
import type { AsrFieldRequest, AsrResult } from '../../api/asr'

export type SheetVoiceFieldKind = 'number' | 'text'

export type SheetVoicePhase = 'ready' | 'recording' | 'uploading' | 'review'

export interface SheetVoiceField {
  code: string
  caption: string
  key: string
  type: SheetVoiceFieldKind
  controlType: ControlType
  /** 文书项 extProperties.AsrMin / AsrMax；未配置则不传给 ASR */
  min?: number | null
  max?: number | null
}

export interface SheetVoiceReviewRow extends SheetVoiceField {
  value: string
  missing: boolean
  outOfRange: boolean
}

export interface SheetVoiceFieldState {
  data: {
    value: unknown
    text?: unknown
  }
  ui?: {
    visible?: 0 | 1
    isReadonly?: 0 | 1
    disabled?: 0 | 1
  }
}

/** 表单引擎只需暴露字段状态；护理记录、评估、体温单等引擎结构一致。 */
export interface SheetVoiceStateReader {
  getFieldState: (fieldCode: string) => SheetVoiceFieldState
}

export interface SheetVoiceInput {
  fields: SheetVoiceField[]
  currentValues: Record<string, string>
}

const TEXT_INPUT_TYPES = new Set<ControlType>(['Text', 'Memo'])

export function isTextInputControlType(controlType: ControlType | string): boolean {
  return TEXT_INPUT_TYPES.has(controlType as ControlType)
}

/** 语音关键词：caption 去掉末尾括号单位，例如 体温(℃) → 体温。 */
export function asrKeyFromCaption(caption: string): string {
  const trimmed = caption.trim()
  return trimmed.replace(/\s*[（(][^（）()]*[）)]\s*$/, '').trim() || trimmed
}

/** 文书项配置了 AsrKey 时优先使用，否则回退到标题。 */
export function asrKeyFromItem(item: SheetItemData): string {
  const explicit = item.extProperties?.AsrKey
  if (typeof explicit === 'string' && explicit.trim()) return explicit.trim()
  return asrKeyFromCaption(item.caption)
}

function itemsOf(source: Pick<SheetConfigData, 'items'> | SheetItemData[]): SheetItemData[] {
  return Array.isArray(source) ? source : source.items
}

function asrBound(raw: unknown): number | null {
  if (raw == null || (typeof raw === 'string' && !raw.trim())) return null
  const value = Number(raw)
  return Number.isFinite(value) ? value : null
}

function fieldOf(item: SheetItemData): SheetVoiceField | null {
  if (isFlagOn(toFlag(item.extProperties?.Hide))) return null
  if (isFlagOn(toFlag(item.extProperties?.ReadOnly))) return null
  const type: SheetVoiceFieldKind | null = isNumberControlType(item.controlType)
    ? 'number'
    : isTextInputControlType(item.controlType)
      ? 'text'
      : null
  if (!type) return null
  const key = asrKeyFromItem(item)
  if (!key) return null
  return {
    code: item.code,
    caption: item.caption,
    key,
    type,
    controlType: item.controlType,
    min: asrBound(item.extProperties?.AsrMin),
    max: asrBound(item.extProperties?.AsrMax),
  }
}

function isAvailable(state: SheetVoiceFieldState | undefined): boolean {
  if (!state?.ui) return true
  if (state.ui.visible === 0) return false
  if (state.ui.isReadonly === 1) return false
  if (state.ui.disabled === 1) return false
  return true
}

function stateValue(state: SheetVoiceFieldState): string {
  const { value, text } = state.data
  if (value != null && String(value) !== '') return String(value)
  return text == null ? '' : String(text)
}

/** 只收集 Number / Text / Memo；同 key 保留先出现的项。 */
export function collectSheetVoiceFields(
  source: Pick<SheetConfigData, 'items'> | SheetItemData[],
  options: { isAvailable?: (field: SheetVoiceField) => boolean } = {},
): SheetVoiceField[] {
  const seen = new Set<string>()
  const fields: SheetVoiceField[] = []
  for (const item of itemsOf(source)) {
    const field = fieldOf(item)
    if (!field || seen.has(field.key)) continue
    if (options.isAvailable && !options.isAvailable(field)) continue
    seen.add(field.key)
    fields.push(field)
  }
  return fields
}

/**
 * 把文书配置抽成语音输入所需的字段与当前值。
 * 传入引擎时按运行态 visible / readonly / disabled 过滤；不传则只按静态配置过滤。
 */
export function prepareSheetVoiceInput(
  source: Pick<SheetConfigData, 'items'> | SheetItemData[],
  reader?: SheetVoiceStateReader,
): SheetVoiceInput {
  const seen = new Set<string>()
  const fields: SheetVoiceField[] = []
  const currentValues: Record<string, string> = {}
  for (const item of itemsOf(source)) {
    const field = fieldOf(item)
    if (!field || seen.has(field.key)) continue
    const state = reader?.getFieldState(field.code)
    if (!isAvailable(state)) continue
    seen.add(field.key)
    fields.push(field)
    if (state) {
      const value = stateValue(state)
      if (value) currentValues[field.code] = value
    }
  }
  return { fields, currentValues }
}

/** 文书字段 → ASR 前置 JSON；未配置 AsrMin/AsrMax 时保持字段省略。 */
export function toAsrFieldRequests(fields: SheetVoiceField[]): AsrFieldRequest[] {
  return fields.map(({ key, type, min, max }) => {
    const request: AsrFieldRequest = { key, type }
    if (min != null) request.min = min
    if (max != null) request.max = max
    return request
  })
}

export function buildVoiceReviewRows(
  fields: SheetVoiceField[],
  result: AsrResult,
  previousValues: Map<string, string> = new Map(),
): SheetVoiceReviewRow[] {
  const missing = new Set(result.missing)
  const outOfRange = new Set(result.outOfRange)
  return fields.map((field) => {
    const raw = result.values[field.key]
    const recognized = raw == null ? '' : String(raw)
    const value = recognized || (previousValues.get(field.code) ?? '')
    return {
      ...field,
      value,
      missing: !value && missing.has(field.key),
      outOfRange: outOfRange.has(field.key),
    }
  })
}
