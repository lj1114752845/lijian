import { request } from './http'

export interface HandPatientModel {
  id: number
  code: string
  name: string
  fieldsJson: string
  defaultJson: string | null
  sortOrder: number
  enabled: number
}

export interface UpsertHandPatientModelPayload {
  code?: string
  name: string
  fieldsJson: string
  defaultJson?: string | null
  sortOrder: number
  enabled: number
}

export interface HandPatientModelRule {
  id: number
  modelCode: string
  priority: number
  /** JSONata 布尔表达式 */
  matchJson: string
  wardCode: string
  enabled: number
}

export interface UpsertHandPatientModelRulePayload {
  modelCode: string
  priority: number
  matchJson: string
  wardCode?: string
  enabled: number
}

/** 与后端 / 病人行列对齐的可配置字段 */
export const HAND_FIELD_OPTIONS = [
  { value: 'focus_note', label: '交班要点' },
  { value: 'situation', label: 'S 现状' },
  { value: 'background', label: 'B 背景' },
  { value: 'assessment', label: 'A 评估' },
  { value: 'recommendation', label: 'R 建议' },
  { value: 'todo_text', label: '待办' },
] as const

/** 匹配规则常用 JSONata 草稿（现阶段用护理级别 + 风险标判断） */
export const HAND_MATCH_SNIPPETS = [
  { label: '兜底', value: 'true' },
  { label: '特级护理', value: 'nurseLevel = "SPECIAL"' },
  { label: '风险标-危', value: '$contains(riskTags, "危")' },
  { label: '风险标-重', value: '$contains(riskTags, "重")' },
  { label: '风险标-跌倒', value: '$contains(riskTags, "跌倒")' },
  {
    label: '特级或危/重风险',
    value: 'nurseLevel = "SPECIAL" or $contains(riskTags, "危") or $contains(riskTags, "重")',
  },
] as const

export type HandFieldDef = { code: string; required: boolean }

export function parseFieldsJson(raw: string | null | undefined): HandFieldDef[] {
  try {
    const arr = JSON.parse(raw || '[]')
    if (!Array.isArray(arr)) return []
    return arr
      .map((el) => {
        if (!el || typeof el !== 'object') return null
        const code = String((el as { code?: unknown }).code ?? '').trim()
        if (!code) return null
        return {
          code,
          required: Boolean((el as { required?: unknown }).required),
        }
      })
      .filter((x): x is HandFieldDef => x != null)
  } catch {
    return []
  }
}

export function buildFieldsJson(fields: HandFieldDef[]): string {
  return JSON.stringify(fields.map((f) => ({ code: f.code, required: f.required })))
}

/** 默认文案：字段 -> 固定文字或 JSONata 表达式 */
export type HandFieldDefaults = Record<string, string>

export function parseDefaultJson(raw: string | null | undefined): HandFieldDefaults {
  try {
    const obj = JSON.parse(raw || '{}')
    if (!obj || typeof obj !== 'object' || Array.isArray(obj)) return {}
    const out: HandFieldDefaults = {}
    for (const [key, value] of Object.entries(obj)) {
      if (typeof value === 'string') out[key] = value
    }
    return out
  } catch {
    return {}
  }
}

export function buildDefaultJson(
  defaults: HandFieldDefaults,
  fieldCodes: string[],
): string | null {
  const obj: HandFieldDefaults = {}
  for (const code of fieldCodes) {
    const text = (defaults[code] ?? '').trim()
    if (text) obj[code] = text
  }
  return Object.keys(obj).length ? JSON.stringify(obj) : null
}

export function listHandPatientModels(): Promise<HandPatientModel[]> {
  return request<HandPatientModel[]>('/handover/patient-models')
}

export function createHandPatientModel(body: UpsertHandPatientModelPayload): Promise<HandPatientModel> {
  return request<HandPatientModel>('/handover/patient-models', {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function updateHandPatientModel(
  id: number,
  body: UpsertHandPatientModelPayload,
): Promise<HandPatientModel> {
  return request<HandPatientModel>(`/handover/patient-models/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}

export function deleteHandPatientModel(id: number): Promise<void> {
  return request<void>(`/handover/patient-models/${id}`, { method: 'DELETE' })
}

export function listHandPatientModelRules(wardCode?: string): Promise<HandPatientModelRule[]> {
  const q = wardCode?.trim() ? `?wardCode=${encodeURIComponent(wardCode.trim())}` : ''
  return request<HandPatientModelRule[]>(`/handover/patient-model-rules${q}`)
}

export function createHandPatientModelRule(
  body: UpsertHandPatientModelRulePayload,
): Promise<HandPatientModelRule> {
  return request<HandPatientModelRule>('/handover/patient-model-rules', {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function updateHandPatientModelRule(
  id: number,
  body: UpsertHandPatientModelRulePayload,
): Promise<HandPatientModelRule> {
  return request<HandPatientModelRule>(`/handover/patient-model-rules/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}

export function deleteHandPatientModelRule(id: number): Promise<void> {
  return request<void>(`/handover/patient-model-rules/${id}`, { method: 'DELETE' })
}
