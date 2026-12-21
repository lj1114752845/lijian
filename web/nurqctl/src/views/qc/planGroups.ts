/**
 * 检查计划批次聚合（业务：同一批下发的计划按批次合成一行展示）。
 * 纯函数：入参是计划数组与「仅逾期」开关，出参是已排序的分组，便于单测与复用。
 */
import type { QcCheckPlan } from '../../api/check'
import { isOverdueUnstarted } from '../../utils/checkPlanSchedule'

export interface PlanGroup {
  key: string
  batchNo: string | null
  title: string
  plannedDate: string
  checklistName: string | null
  plans: QcCheckPlan[]
  plannedCount: number
  overdueCount: number
}

export function buildPlanGroups(plans: QcCheckPlan[], overdueOnly: boolean): PlanGroup[] {
  const source = overdueOnly
    ? plans.filter((p) => isOverdueUnstarted(p.status, p.plannedDate))
    : plans
  const map = new Map<string, QcCheckPlan[]>()
  for (const p of source) {
    const key = (p.batchNo || '').trim() || `solo-${p.id}`
    const list = map.get(key) || []
    list.push(p)
    map.set(key, list)
  }
  const groups: PlanGroup[] = []
  for (const [key, list] of map) {
    const sorted = [...list].sort((a, b) => a.id - b.id)
    const head = sorted[0]
    groups.push({
      key,
      batchNo: head.batchNo?.trim() || null,
      title: head.title,
      plannedDate: head.plannedDate ?? '',
      checklistName: head.checklistName,
      plans: sorted,
      plannedCount: sorted.filter((p) => p.status === 'PLANNED').length,
      overdueCount: sorted.filter((p) => isOverdueUnstarted(p.status, p.plannedDate)).length,
    })
  }
  groups.sort((a, b) => {
    const da = a.plannedDate || ''
    const db = b.plannedDate || ''
    if (da !== db) return db.localeCompare(da)
    return (b.batchNo || b.key).localeCompare(a.batchNo || a.key)
  })
  return groups
}
