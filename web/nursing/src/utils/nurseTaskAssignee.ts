import type { NurseTaskItem } from '../api/nurseTasks'

/** 有指派人且非本人时返回提示文案；可执行则返回 null。 */
export function nurseTaskAssigneeBlockReason(
  row: NurseTaskItem,
  empNo: string | null | undefined,
): string | null {
  const assignee = (row.assigneeEmpNo || '').trim()
  if (!assignee) return null
  const me = (empNo || '').trim()
  if (!me) return '该任务已指派，请重新登录后再操作'
  if (assignee.toUpperCase() === me.toUpperCase()) return null
  const who = (row.assigneeName || '').trim() || assignee
  return `该任务已指派给${who}，仅责任人可操作`
}
