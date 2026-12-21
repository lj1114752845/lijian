/** 护理任务筛选项：手术通知/巡视/文书；危急值由强制弹窗签收，床旁与质控已抽离。 */
export type NurseTaskTypeFilter = 'all' | 'his_surgery_notice' | 'patrol' | 'sheet'

export const NURSE_TASK_TYPE_TABS: { key: NurseTaskTypeFilter; label: string }[] = [
  { key: 'all', label: '全部类型' },
  { key: 'his_surgery_notice', label: '手术通知' },
  { key: 'patrol', label: '巡视' },
  { key: 'sheet', label: '文书填写' },
]

const TASK_TYPE_LABELS: Record<string, string> = {
  his_surgery_notice: '手术通知',
  patrol: '巡视',
  sheet: '文书填写',
}

export function nurseTaskTypeLabel(
  taskType: string | null | undefined,
  titleOrRef?: string | null,
): string {
  void titleOrRef
  const key = (taskType ?? '').trim()
  return TASK_TYPE_LABELS[key] ?? (key || '—')
}
