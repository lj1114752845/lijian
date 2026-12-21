import type { Flag } from '../types/config'

export type { Flag }

const ITEM_EXT_FLAG_KEYS = ['ReadOnly', 'Hide', 'Required', 'HideClear'] as const

const SHEET_EXT_FLAG_KEYS = ['PrintEditable', 'HideUnderlineInPreview'] as const

/** 扩展属性布尔：支持 1/0、true/false、'1'/'0'。无法识别时返回 null。 */
export function parseExtBool(value: unknown): boolean | null {
  if (value === undefined || value === null || value === '') return null
  if (value === true || value === 1 || value === '1') return true
  if (value === false || value === 0 || value === '0') return false
  if (typeof value === 'string') {
    const s = value.trim().toLowerCase()
    if (s === 'true' || s === 'yes') return true
    if (s === 'false' || s === 'no') return false
  }
  return null
}

/** 归一成 0/1；无法识别时用 whenNull */
export function toFlag(value: unknown, whenNull: Flag = 0): Flag {
  const parsed = parseExtBool(value)
  if (parsed === null) return whenNull
  return parsed ? 1 : 0
}

export function isFlagOn(value: unknown): boolean {
  return parseExtBool(value) === true
}

function normalizeFlagFields<T extends Record<string, unknown>>(
  ext: T | null | undefined,
  keys: readonly string[],
): T | null {
  if (!ext) return null
  const out = { ...ext }
  for (const key of keys) {
    if (!Object.prototype.hasOwnProperty.call(out, key)) continue
    const raw = out[key]
    if (raw === undefined || raw === null || raw === '') continue
    const parsed = parseExtBool(raw)
    if (parsed !== null) (out as Record<string, unknown>)[key] = parsed ? 1 : 0
  }
  return out
}

export function normalizeItemExtFlags<T extends Record<string, unknown>>(
  ext: T | null | undefined,
): T | null {
  return normalizeFlagFields(ext, ITEM_EXT_FLAG_KEYS)
}

export function normalizeSheetExtFlags<T extends Record<string, unknown>>(
  ext: T | null | undefined,
): T | null {
  return normalizeFlagFields(ext, SHEET_EXT_FLAG_KEYS)
}
