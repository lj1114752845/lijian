import { isFlagOn, isNumberControlType, toFlag } from '@sheet/core'
import type { ControlType, SheetConfigData, SheetItemData } from '@sheet/core'

export type SheetVoiceFieldKind = 'number' | 'text'

export interface SheetVoiceField {
  code: string
  caption: string
  key: string
  type: SheetVoiceFieldKind
  controlType: ControlType
  min?: number | null
  max?: number | null
}

export interface SheetVoiceFieldState {
  data: { value: unknown; text?: unknown }
  ui?: {
    visible?: 0 | 1
    isReadonly?: 0 | 1
    disabled?: 0 | 1
  }
}

export interface SheetVoiceStateReader {
  getFieldState: (fieldCode: string) => SheetVoiceFieldState
}

export interface SheetVoiceInput {
  fields: SheetVoiceField[]
  currentValues: Record<string, string>
}

const TEXT_INPUT_TYPES = new Set<ControlType>(['Text', 'Memo'])

export function asrKeyFromCaption(caption: string): string {
  const trimmed = caption.trim()
  return trimmed.replace(/\s*[（(][^（）()]*[）)]\s*$/, '').trim() || trimmed
}

function asrKeyFromItem(item: SheetItemData): string {
  const explicit = item.extProperties?.AsrKey
  if (typeof explicit === 'string' && explicit.trim()) return explicit.trim()
  return asrKeyFromCaption(item.caption)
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
    : TEXT_INPUT_TYPES.has(item.controlType)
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
  return state.ui.visible !== 0 && state.ui.isReadonly !== 1 && state.ui.disabled !== 1
}

/** 把文书配置抽成语音字段；运行态过滤隐藏/只读/禁用项。 */
export function prepareSheetVoiceInput(
  config: Pick<SheetConfigData, 'items'>,
  reader?: SheetVoiceStateReader,
): SheetVoiceInput {
  const seen = new Set<string>()
  const fields: SheetVoiceField[] = []
  const currentValues: Record<string, string> = {}
  for (const item of config.items) {
    const field = fieldOf(item)
    if (!field || seen.has(field.key)) continue
    const state = reader?.getFieldState(field.code)
    if (!isAvailable(state)) continue
    seen.add(field.key)
    fields.push(field)
    const value = state?.data.value != null && String(state.data.value) !== ''
      ? String(state.data.value)
      : state?.data.text == null
        ? ''
        : String(state.data.text)
    if (value) currentValues[field.code] = value
  }
  return { fields, currentValues }
}
