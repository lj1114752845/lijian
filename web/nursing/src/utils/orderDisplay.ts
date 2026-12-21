import type { HisOrderItem } from '../api/orders'

/** 医嘱成组（组合医嘱按 comboId 连续行合并）。 */
export interface OrderGroup {
  key: string
  comboId: string | null
  recipeId: string | null
  lines: HisOrderItem[]
}

export type OrderTagType = 'default' | 'info' | 'success' | 'warning' | 'error'

function groupKeyOf(r: HisOrderItem): string {
  const c = (r.comboId || '').trim()
  return c || `\0${r.hisOrderId}`
}

export function buildOrderGroups(rows: HisOrderItem[]): OrderGroup[] {
  const out: OrderGroup[] = []
  for (const r of rows) {
    const key = groupKeyOf(r)
    const last = out[out.length - 1]
    if (last && last.key === key) {
      last.lines.push(r)
    } else {
      out.push({
        key,
        comboId: (r.comboId || '').trim() || null,
        recipeId: (r.recipeId || '').trim() || null,
        lines: [r],
      })
    }
  }
  return out
}

export function groupHead(g: OrderGroup): HisOrderItem {
  return g.lines[0]
}

export function groupMatchesLongTemp(g: OrderGroup, filter: string): boolean {
  if (!filter) return true
  return (groupHead(g).longTempFlag || '').trim().toUpperCase() === filter
}

/** 现行关单码：STOPPED|CANCELLED（厂家杂码须在 his-adapter 转换） */
export function hisOrderClosed(raw?: string | null): boolean {
  const u = (raw || '').trim().toUpperCase()
  return u === 'CANCELLED' || u === 'STOPPED'
}

export function hisOrderStatusText(raw?: string | null): string {
  const v = (raw || '').trim()
  if (!v) return '—'
  const map: Record<string, string> = {
    NEW: '新开',
    VERIFIED: '已校对',
    STOPPED: '已停止',
    CANCELLED: '已作废',
    PENDING: '待处理',
  }
  return map[v.toUpperCase()] ?? v
}

/** 停止/作废用醒目标签；其余只展示中文文案。 */
export function hisOrderStatusTagType(raw?: string | null): 'error' | 'warning' | null {
  const u = (raw || '').trim().toUpperCase()
  if (u === 'CANCELLED') return 'error'
  if (u === 'STOPPED') return 'warning'
  return null
}

export function longTempText(raw?: string | null): string {
  switch ((raw || '').trim().toUpperCase()) {
    case 'LONG':
      return '长期'
    case 'TEMP':
      return '临时'
    default:
      return '—'
  }
}

export function orderClassText(raw?: string | null): string {
  const v = (raw || '').trim()
  if (!v) return '—'
  const map: Record<string, string> = {
    DRUG: '药品',
    CARE: '护理',
    LAB: '检验',
    EXAM: '检查',
    DIET: '饮食',
    NURSE_LEVEL: '护理级别',
  }
  return map[v.toUpperCase()] ?? v
}

/** 检查检验申请展示态（adapter 归一5态）→ 中文标签；原始码供 tooltip 查阅。 */
export function applyStatusText(raw?: string | null): string {
  const v = (raw || '').trim().toUpperCase()
  const map: Record<string, string> = {
    APPLIED: '申请中',
    SCHEDULED: '已预约',
    IN_PROGRESS: '执行中',
    COMPLETED: '已完成',
    CANCELLED: '已取消',
  }
  return map[v] ?? ''
}

export function applyStatusTagType(raw?: string | null): OrderTagType {
  switch ((raw || '').trim().toUpperCase()) {
    case 'COMPLETED':
      return 'success'
    case 'IN_PROGRESS':
      return 'info'
    case 'SCHEDULED':
      return 'warning'
    case 'CANCELLED':
      return 'error'
    default:
      return 'default'
  }
}

/** 仅检查检验类医嘱展示申请状态（药品/护理等无申请态）。 */
export function isLabExamClass(raw?: string | null): boolean {
  const u = (raw || '').trim().toUpperCase()
  return u === 'LAB' || u === 'EXAM'
}

export function groupReviewLabel(g: OrderGroup): { text: string; type: OrderTagType } {
  if (g.lines.every((r) => hisOrderClosed(r.orderStatus))) {
    const allCancel = g.lines.every((r) => (r.orderStatus || '').trim().toUpperCase() === 'CANCELLED')
    const allStop = g.lines.every((r) => (r.orderStatus || '').trim().toUpperCase() === 'STOPPED')
    if (allCancel) return { text: '已作废', type: 'error' }
    if (allStop) return { text: '已停止', type: 'warning' }
    return { text: '已停止/作废', type: 'warning' }
  }
  if (g.lines.some((r) => r.reviewChanged && (r.reviewStatus || 'PENDING').toUpperCase() === 'PENDING')) {
    return { text: '待重审', type: 'error' }
  }
  const st = (groupHead(g).reviewStatus || 'PENDING').toUpperCase()
  switch (st) {
    case 'APPROVED':
      return { text: '已通过', type: 'success' }
    case 'REJECTED':
      return { text: '已退回', type: 'warning' }
    default:
      return { text: '待审核', type: 'info' }
  }
}

export function groupCanReview(g: OrderGroup): boolean {
  return (
    g.lines.length > 0 &&
    g.lines.every((r) => (r.reviewStatus || 'PENDING').toUpperCase() === 'PENDING' && !hisOrderClosed(r.orderStatus))
  )
}

export function groupHasClosed(g: OrderGroup): boolean {
  return g.lines.some((r) => hisOrderClosed(r.orderStatus))
}

export function groupClosed(g: OrderGroup): boolean {
  return g.lines.every((r) => hisOrderClosed(r.orderStatus))
}
