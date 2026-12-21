import type { SelectOption } from 'naive-ui'

/** 不良事件状态筛选项（与 nurqctl `api/adverse.STATUS_OPTIONS` 同契约）。 */
export const ADVERSE_STATUS_OPTIONS: SelectOption[] = [
  { label: '草稿', value: 'DRAFT' },
  { label: '待处理', value: 'SUBMITTED' },
  { label: '已退回', value: 'RETURNED' },
  { label: '分析中', value: 'ANALYZING' },
  { label: '整改中', value: 'IMPROVING' },
  { label: '已结案', value: 'CLOSED' },
]
