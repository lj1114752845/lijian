import { toFlag } from '../utils/extBool'

/**
 * 脚本统一返回契约（全方言一致，脚本只修改所属字段自身）：
 * - JS：return { visible: 1, required: 1, value: 'x', ... }
 * - SQL：SELECT 列名即属性。例：SELECT 0 AS visible, 1 AS required, 'x' AS value
 * - 跨字段一律经 triggerFields + 目标字段自己的脚本联动
 *
 * UI 键与 item.ui 对齐：visible / required / readonly / style（0/1；readonly 写入 ui.isReadonly）
 * 数据键与 item.data 对齐：value / text / additionalText / score
 * validate / message 发全局消息，不写入 item.errors
 */

export type ChangeKey =
  | 'value'
  | 'text'
  | 'additionalText'
  | 'visible'
  | 'readonly'
  | 'required'
  | 'style'
  | 'validate'
  | 'score'
  | 'message'

export interface SelfChange {
  key: ChangeKey
  value: unknown
}

export interface ValidatePayload {
  isValid: boolean
  message?: string
}

/** 脚本/SQL 返回列名（大小写不敏感）→ 现行 ChangeKey；无蛇形/旧别名 */
const CHANGE_KEY_ALIASES: Record<string, ChangeKey> = {
  value: 'value',
  text: 'text',
  additionaltext: 'additionalText',
  score: 'score',
  visible: 'visible',
  required: 'required',
  readonly: 'readonly',
  style: 'style',
  validate: 'validate',
  message: 'message',
}

/** 脚本/SQL 返回的 key 归一化（大小写不敏感） */
export function canonicalizeChangeKey(raw: string): ChangeKey | null {
  return CHANGE_KEY_ALIASES[raw.trim().toLowerCase()] ?? null
}

const UI_CHANGE_KEYS = new Set<ChangeKey>(['visible', 'required', 'readonly'])

/** UI 开关归一为 0/1，其余原样 */
export function normalizeChangeValue(key: ChangeKey, value: unknown): unknown {
  if (UI_CHANGE_KEYS.has(key)) return toFlag(value)
  return value
}
