/**
 * 选项型字段（Radio / Checkbox / Select / MultiSelect）编码与展示合成。
 *
 * - value：选项编码（多选逗号分隔）
 * - text：选项名称展示（多选中文逗号连接；不含「其他」手输）
 * - additionalText：「其他」类补充说明
 */

import { isFlagOn } from '../utils/extBool'
import type { Flag } from '../types/config'

export interface ChoiceOptionLike {
  value: string
  text: string
  allowAdditional?: Flag | null
}

export interface ChoiceSnapshot {
  value: string | null
  text: string | null
  additionalText: string | null
}

const CODE_SEP = ','
const DISPLAY_SEP = '，'

export function parseCodes(value: string | null | undefined): string[] {
  if (!value) return []
  return value
    .split(CODE_SEP)
    .map((s) => s.trim())
    .filter(Boolean)
}

export function composeChoice(
  options: ChoiceOptionLike[],
  codes: string[],
  additionalText?: string | null,
): ChoiceSnapshot {
  if (codes.length === 0) {
    return { value: null, text: null, additionalText: null }
  }
  const byCode = new Map(options.map((o) => [o.value, o]))
  const labels = codes.map((code) => byCode.get(code)?.text ?? code)
  const note = (additionalText ?? '').trim()
  const hasAdditional = codes.some((c) => isFlagOn(byCode.get(c)?.allowAdditional))
  return {
    value: codes.join(CODE_SEP),
    text: labels.join(DISPLAY_SEP),
    additionalText: hasAdditional && note ? note : hasAdditional ? (note || null) : null,
  }
}

/** 已选中的 allowAdditional 选项中，尚未填写补充说明的项 */
export function missingAdditionalOptions(
  options: ChoiceOptionLike[],
  value: string | null,
  additionalText: string | null,
): ChoiceOptionLike[] {
  const codes = parseCodes(value)
  const note = (additionalText ?? '').trim()
  if (note) return []
  return options.filter((o) => codes.includes(o.value) && isFlagOn(o.allowAdditional))
}
