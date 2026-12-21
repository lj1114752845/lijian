import type { BloodBagItem } from '../api/transfusion'

/** 血袋下一步动作文案（与 PDA 执行链一致）。 */
export const ACTION_LABEL: Record<string, string> = {
  RECEIVE: '待核收',
  START: '待开始',
  OBSERVE: '待开始后观察',
  END: '待结束',
  POST_OBSERVE: '待结束后观察',
  RECYCLE: '待回收',
  RECORD: '待输血记录',
  PRE_ASSESS: '待输血前评估',
  VITAL: '待记录输血中体征',
  POST_ASSESS: '待输血后评估',
}

/**
 * 血袋「环节」：后端按时间戳推导（received_at/started_at/ended_at/returned_at），不落库；
 * 血袋 status 只有结论码（-1 未走完 / 1 已完成 / 2 已取消 / 3 执行中作废）。
 */
export const STAGE_LABEL: Record<string, string> = {
  ISSUED: '已发血',
  RECEIVED: '已核收',
  STARTED: '输注中',
  ENDED: '已结束',
  RETURNED: '已回收',
}

/** 血袋有结论时先说结论（进度已无意义），否则说走到哪一环节。 */
export const BAG_CONCLUSION_LABEL: Record<number, string> = {
  1: '已完成',
  2: '已取消',
  3: '执行中作废',
}

/** 输血病例（一次输血）状态由后端流转维护，与血袋结论码不是一套。 */
export const CASE_STATUS_LABEL: Record<string, string> = {
  ISSUED: '已发血',
  RECEIVED: '已核收',
  INFUSING: '输注中',
  ENDED: '已结束',
  COMPLETED: '已完成',
  REACTION: '输血反应',
  CANCELLED: '已取消',
  VOIDED: '执行中作废',
}

// 筛选项与列表文案同源：选「已核收」筛出的行一定显示已核收。
export const STAGE_OPTIONS = [
  { label: '全部环节', value: '' },
  ...Object.entries(STAGE_LABEL).map(([value, label]) => ({ label, value })),
]

/** 一次输血 = 一组；多个血袋及其时间都挂在组下。 */
export interface BagGroup {
  transfusionId: string
  transfusionNo: string
  requestNo?: string | null
  cureNo: string
  bedNo?: string | null
  patientName?: string | null
  productSummary?: string | null
  totalVolume?: string | null
  caseStatus: string
  startedAt?: string | null
  endedAt?: string | null
  bags: BloodBagItem[]
}

export function buildBagGroups(rows: BloodBagItem[]): BagGroup[] {
  const map = new Map<string, BagGroup>()
  for (const row of rows) {
    let group = map.get(row.transfusionId)
    if (!group) {
      group = {
        transfusionId: row.transfusionId,
        transfusionNo: row.transfusionNo,
        requestNo: row.requestNo,
        cureNo: row.cureNo,
        bedNo: row.bedNo,
        patientName: row.patientName,
        productSummary: row.productSummary,
        totalVolume: row.totalVolume,
        caseStatus: row.transfusionStatus,
        startedAt: row.transfusionStartedAt,
        endedAt: row.transfusionEndedAt,
        bags: [],
      }
      map.set(row.transfusionId, group)
    }
    group.bags.push(row)
  }
  for (const group of map.values()) {
    group.bags.sort((a, b) => {
      const byPending = (a.nextAction ? 0 : 1) - (b.nextAction ? 0 : 1)
      if (byPending !== 0) return byPending
      const byIssue = (a.issueTime ?? '').localeCompare(b.issueTime ?? '')
      return byIssue !== 0 ? byIssue : a.bagNo.localeCompare(b.bagNo)
    })
  }
  return [...map.values()]
}

export function groupPatientLabel(group: BagGroup): string {
  const name = (group.patientName ?? '').trim()
  const bed = (group.bedNo ?? '').trim()
  if (bed && name) return `${bed}床 ${name}`
  return name || bed || group.cureNo
}

export function caseStatusText(status?: string | null): string {
  const key = (status ?? '').trim().toUpperCase()
  return CASE_STATUS_LABEL[key] ?? (key || '—')
}

export function bagStatusText(bag: Pick<BloodBagItem, 'status' | 'stage'>): string {
  if (bag.status !== -1) return BAG_CONCLUSION_LABEL[bag.status] ?? ''
  return STAGE_LABEL[(bag.stage ?? '').toUpperCase()] ?? bag.stage
}

export function pendingCount(group: BagGroup): number {
  return group.bags.filter((b) => !!b.nextAction).length
}

export function caseTimeText(group: BagGroup): string {
  const parts = [
    group.startedAt ? `开始 ${fmtTime(group.startedAt)}` : '',
    group.endedAt ? `结束 ${fmtTime(group.endedAt)}` : '',
  ].filter(Boolean)
  return parts.length ? parts.join(' · ') : '尚未开始'
}

export function bagTimeText(bag: BloodBagItem): string {
  return [
    bag.receivedAt ? `核收 ${fmtTime(bag.receivedAt)}` : '',
    bag.startedAt ? `开始 ${fmtTime(bag.startedAt)}` : '',
    bag.endedAt ? `结束 ${fmtTime(bag.endedAt)}` : '',
    bag.returnedAt ? `回收 ${fmtTime(bag.returnedAt)}` : '',
  ]
    .filter(Boolean)
    .join(' · ') || '暂无执行时间'
}

export function actionLabel(row: BloodBagItem): string {
  if (!row.nextAction) return ''
  return ACTION_LABEL[row.nextAction] ?? `待${row.nextActionName ?? row.nextAction}`
}

export function fmtTime(v?: string | null): string {
  if (!v) return '—'
  const d = new Date(v)
  if (Number.isNaN(d.getTime())) return v
  return d.toLocaleString('zh-CN', { hour12: false })
}

/** 事件 HIS 回写状态文案（与移动端输血详情一致）。 */
const OUTBOUND_LABEL: Record<string, string> = {
  SUCCESS: '已回写 HIS',
  LOCAL: '本地留痕',
}

export function outboundLabel(status?: string | null): string {
  return OUTBOUND_LABEL[(status ?? '').trim().toUpperCase()] ?? ''
}
