/**
 * 体征录入页的静态选项与映射（纯常量，无状态）。
 * 从 VitalsView.vue 抽出，页面只引用不复制。
 */

/** 时点模式：常规(布局时点) / 自由(任意时分) / 24小时 */
export type TimeMode = 'routine' | 'free' | 'h24'

/** 元数据 VITAL_ENTRY_MODE → 页面时点模式 */
export const ENTRY_MODE_TO_UI: Record<string, TimeMode> = {
  ROUTINE: 'routine',
  FREE: 'free',
  H24: 'h24',
}

/** 页面时点模式 → 元数据码（保存/回显用） */
export const UI_TO_ENTRY_MODE: Record<TimeMode, string> = {
  routine: 'ROUTINE',
  free: 'FREE',
  h24: 'H24',
}

/** 元数据缺失时的兜底录入模式 */
export const FALLBACK_ENTRY_MODES: { code: string; name: string }[] = [
  { code: 'ROUTINE', name: '常规' },
  { code: 'FREE', name: '自由时间' },
  { code: 'H24', name: '24小时' },
]

export const tempRouteOptions: { label: string; value: string }[] = [
  { label: '口温', value: 'oral' },
  { label: '腋温', value: 'axillary' },
  { label: '肛温', value: 'rectal' },
]

export const slotStatusOptions: { label: string; value: string }[] = [
  { label: '正常', value: 'none' },
  { label: '拒测', value: 'refused' },
  { label: '不升', value: 'not_rising' },
  { label: '测不出', value: 'unmeasurable' },
  { label: '外出', value: 'out' },
]

/** 大便：次数可手输；符号类可点选 */
export const stoolSuggestOptions: { label: string; value: string }[] = [
  { label: '※（失禁）', value: '※' },
  { label: '*（人工肛门）', value: '*' },
  { label: 'E/0（灌肠后无大便）', value: 'E/0' },
  { label: 'E/1（灌肠后1次）', value: 'E/1' },
  { label: 'E/2（灌肠后2次）', value: 'E/2' },
  { label: '0', value: '0' },
  { label: '1', value: '1' },
  { label: '2', value: '2' },
  { label: '3', value: '3' },
]

/** 体重备注：测不出体重时的常见说明 */
export const weightNoteSuggestOptions: { label: string; value: string }[] = [
  { label: '卧床', value: '卧床' },
  { label: '轮椅', value: '轮椅' },
  { label: '拒绝测量', value: '拒绝测量' },
]

/** 日项目数据源（大写比较用） */
export const SOURCE_IO_SHEET = 'IO_SHEET'
export const SOURCE_ALLERGY = 'ALLERGY'
