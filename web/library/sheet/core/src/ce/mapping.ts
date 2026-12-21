import { composeChoice, parseCodes } from '../choice/selection'
import type { ControlType } from '../types/config'
import type { SheetItemOption } from '../entities/meta/SheetItemOption'
import { isCeBindableControlType } from './sanitizeConfig'
import { designRequiredPrefix } from './requiredMark'
import type { CeInsertControlPayload, CeValueSet } from './types'

/** Sheet Date* → CE dateFormat（CE 无独立 datetime 类型） */
export function ceDateFormatForControlType(
  controlType: ControlType | string,
): string | null {
  switch (controlType) {
    case 'Date':
      return 'yyyy-MM-dd'
    case 'DateTime':
      return 'yyyy-MM-dd HH:mm:ss'
    case 'Time':
      return 'HH:mm:ss'
    default:
      return null
  }
}

/** Sheet 控件 → CE ControlType */
export function sheetControlToCeType(controlType: ControlType | string): string | null {
  if (!isCeBindableControlType(controlType)) return null
  switch (controlType) {
    case 'Text':
    case 'Number':
    case 'Memo':
    case 'Combobox':
      return 'text'
    case 'Date':
    case 'DateTime':
    case 'Time':
      return 'date'
    case 'Bool':
      return 'checkbox'
    case 'Select':
      return 'select'
    case 'MultiSelect':
    case 'Checkbox':
      return 'checkbox'
    case 'Radio':
      return 'radio'
    default:
      return null
  }
}

export function optionsToValueSets(
  options: Array<Pick<SheetItemOption, 'value' | 'text'> | { value: string; text: string }>,
): CeValueSet[] {
  return options.map((o) => ({
    code: String(o.value ?? ''),
    value: String(o.text ?? o.value ?? ''),
  }))
}

/** 配置布局：占位控件提示 = 占位:{字段标题} */
export function ceLayoutPlaceholder(name?: string): string {
  const n = (name ?? '').trim() || '未挂字段'
  return `占位:${n}`
}

/** CE extension 里存放的填写态提示键（配置态显示用 占位:name，互不覆盖） */
export const CE_FILL_PLACEHOLDER_KEY = 'fillPlaceholder'

export function readFillPlaceholder(extension: unknown): string {
  if (!extension || typeof extension !== 'object') return ''
  const v = (extension as Record<string, unknown>)[CE_FILL_PLACEHOLDER_KEY]
  return typeof v === 'string' ? v.trim() : ''
}

export function withFillPlaceholder(
  extension: unknown,
  fillPlaceholder: string,
): Record<string, unknown> {
  const base =
    extension && typeof extension === 'object' ? { ...(extension as Record<string, unknown>) } : {}
  base[CE_FILL_PLACEHOLDER_KEY] = fillPlaceholder
  return base
}

/** 由 SheetItem 生成 CE 插入载荷（配置态「把字段挂上 CE」） */
export function buildInsertPayloadForItem(input: {
  code: string
  caption: string
  controlType: ControlType | string
  options?: Array<{ value: string; text: string }> | null
  /** 配置态占位默认禁用填写 */
  disabled?: boolean
  /** 必填：配置态在 prefix 显示红星（`*{`） */
  required?: boolean
}): CeInsertControlPayload | null {
  const type = sheetControlToCeType(input.controlType)
  if (!type) return null
  // Combobox→text：选项只供 dom/mobile 快捷填，不推 CE valueSets（CE 无组合框）
  const valueSets =
    type !== 'text' &&
    type !== 'date' &&
    input.options &&
    input.options.length > 0
      ? optionsToValueSets(input.options)
      : null
  const name = input.caption || input.code
  return {
    type,
    conceptId: input.code,
    /** 配置态可见提示 */
    placeholder: ceLayoutPlaceholder(name),
    /** 填写态提示（SheetItem.Placeholder 为空时用） */
    fillPlaceholder: '请输入',
    valueSets,
    underline: true,
    // 方案A：标题收进 control.preText，随 control.hide 一起隐藏
    preText: `${name}：`,
    ...(input.disabled != null ? { disabled: input.disabled } : {}),
    ...(input.required ? { prefix: designRequiredPrefix(true) } : {}),
    ...(type === 'radio' || type === 'checkbox' ? { flexDirection: 'row' as const } : {}),
    ...(ceDateFormatForControlType(input.controlType)
      ? { dateFormat: ceDateFormatForControlType(input.controlType)! }
      : {}),
  }
}

/**
 * CE → Sheet 三元组。
 * 选择类优先 code；多选 code/value 均为逗号分隔时原样写入 value，text 用显示值。
 * additionalText：CE 无独立备注控件；由调用方按选项 allowAdditional 与旧备注归一（见 normalizeCeAdditionalText）。
 */
export function cePayloadToFieldTriple(payload: {
  value?: string | null
  code?: string | null
  controlType?: string | null
}): { value: string | null; text: string | null; additionalText?: string | null } {
  const rawCode = payload.code
  const rawValue = payload.value
  if (rawCode != null && String(rawCode).length > 0) {
    return {
      value: String(rawCode),
      text: rawValue != null ? String(rawValue) : String(rawCode),
    }
  }
  if (rawValue == null || rawValue === '') {
    return { value: null, text: null, additionalText: null }
  }
  return { value: String(rawValue), text: String(rawValue) }
}

/**
 * CE 变更后的 additionalText：
 * - 非选择类 / 未再选 allowAdditional → 显式 null（避免 setFieldValue(undefined) 残留旧备注）
 * - 仍含「其他」类选项 → 保留旧备注（CE 无法编辑备注）
 */
export function normalizeCeAdditionalText(
  controlType: ControlType | string,
  options: SheetItemOption[],
  value: string | null,
  previousAdditional: string | null | undefined,
): string | null {
  if (!isChoiceControlType(controlType)) return null
  return composeChoice(options, parseCodes(value), previousAdditional).additionalText
}

/** Sheet → CE 写入 */
export function fieldTripleToCeUpdate(
  conceptId: string,
  data: { value: string | null; text: string | null },
  choice: boolean,
): { conceptId: string; value: string | null; code?: string | null } {
  if (choice) {
    // CE setControlValue：SELECT/RADIO/CHECKBOX 的 value 参数实为选项 code（非显示文案）
    return {
      conceptId,
      value: data.value,
    }
  }
  return {
    conceptId,
    value: data.text ?? data.value,
  }
}

const CHOICE = new Set(['Select', 'MultiSelect', 'Radio', 'Checkbox', 'Bool'])

export function isChoiceControlType(controlType: string): boolean {
  return CHOICE.has(controlType)
}
