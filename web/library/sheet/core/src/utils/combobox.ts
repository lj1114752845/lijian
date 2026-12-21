import type { ItemExtPropertiesData } from '../types/config'

/** Combobox 从列表快捷填入时：替换整段 / 追加到末尾 */
export type ComboboxPickMode = 'replace' | 'append'

const APPEND_SEP = '，'

/** 是否 Combobox 控件（自由文本 + 选项快捷填） */
export function isComboboxControlType(controlType: string): boolean {
  return controlType === 'Combobox'
}

/**
 * 读取选择填入模式。缺省 / 非法 → `replace`。
 * 配置键：`ext.ComboboxPickMode` = `replace` | `append`
 */
export function readComboboxPickMode(
  ext: ItemExtPropertiesData | Record<string, unknown> | null | undefined,
): ComboboxPickMode {
  const raw = ext?.ComboboxPickMode
  if (raw === 'append' || raw === 'Append' || raw === 1 || raw === '1') return 'append'
  return 'replace'
}

/**
 * 将选项显示文案写入当前自由文本。
 * - replace：整段替换为选项 text
 * - append：空则等同替换；非空则用中文逗号追加（末尾已是同一文案则不重复）
 */
export function applyComboboxPick(
  current: string | null | undefined,
  optionText: string,
  mode: ComboboxPickMode,
): string {
  const pick = String(optionText ?? '').trim()
  if (!pick) return (current ?? '').trimEnd()
  if (mode === 'replace') return pick
  const cur = String(current ?? '').trimEnd()
  if (!cur) return pick
  if (cur === pick || cur.endsWith(`${APPEND_SEP}${pick}`) || cur.endsWith(pick)) return cur
  return `${cur}${APPEND_SEP}${pick}`
}
