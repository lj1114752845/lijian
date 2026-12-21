/**
 * 交班「患者模型字段」（业务：交班单上每个病人要填哪几栏）。
 * 字段来自模板配置（modelFields），未配置时回退后端约定的默认两栏；
 * code → 实体属性的映射集中在此，避免页面各处硬编码字符串。
 */
import type { HandModelField, HandPatient } from '../../types/handover'

/** 模型未配置字段时的兜底，与后端保持一致 */
export const DEFAULT_MODEL_FIELDS: HandModelField[] = [
  { code: 'focus_note', label: '交班要点', required: false },
  { code: 'todo_text', label: '待办', required: false },
]

export const FIELD_PROP: Record<string, string> = {
  focus_note: 'focusNote',
  situation: 'situation',
  background: 'background',
  assessment: 'assessment',
  recommendation: 'recommendation',
  todo_text: 'todoText',
}

export function modelFieldsOf(p: HandPatient): HandModelField[] {
  return p.modelFields?.length ? p.modelFields : DEFAULT_MODEL_FIELDS
}

export function fieldValue(p: HandPatient, code: string): string {
  const key = FIELD_PROP[code]
  return key ? String((p as unknown as Record<string, unknown>)[key] ?? '') : ''
}

export function setFieldValue(p: HandPatient, code: string, value: string) {
  const key = FIELD_PROP[code]
  if (key) (p as unknown as Record<string, unknown>)[key] = value
}

/** 单行文本（待办）；其余字段为多行 */
export function fieldIsText(code: string): boolean {
  return code === 'todo_text'
}

export function fieldRows(code: string): number {
  return code === 'focus_note' ? 3 : code === 'todo_text' ? 1 : 2
}
