/**
 * 床旁模块状态 / 类型中文展示（PC 只读列表）。
 *
 * 状态码与后端 `WorkStatus` 一致：-1 未完成 / 1 已完成 / 2 未执行取消 / 3 执行中作废 / 4 已执行作废。
 * 状态只回答「有没有结论」：进度看 `currentAction`，输注在途看 `payload.infusionPhase`。
 */

export const BEDSIDE_STATUS = {
  PENDING: -1,
  DONE: 1,
  CANCELLED: 2,
  VOIDED: 3,
  DONE_CANCELLED: 4,
} as const

export type BedsideStatusBucket = 'pending' | 'done' | 'cancelled'

/** 列表桶：只认「有没有终态」，不按作业类型拼状态集合。 */
export function bedsideStatusBucket(status: number | null | undefined): BedsideStatusBucket | null {
  if (status === null || status === undefined) return null
  if (status === BEDSIDE_STATUS.DONE) return 'done'
  if (
    status === BEDSIDE_STATUS.CANCELLED ||
    status === BEDSIDE_STATUS.VOIDED ||
    status === BEDSIDE_STATUS.DONE_CANCELLED
  ) {
    return 'cancelled'
  }
  if (status === BEDSIDE_STATUS.PENDING) return 'pending'
  return null
}

/** 通用状态文案（作废三态统一命名，避免各页各写一套）。 */
export function bedsideStatusLabel(status: number | null | undefined): string {
  switch (status) {
    case BEDSIDE_STATUS.DONE:
      return '已完成'
    case BEDSIDE_STATUS.CANCELLED:
      return '已取消'
    case BEDSIDE_STATUS.VOIDED:
      return '执行中作废'
    case BEDSIDE_STATUS.DONE_CANCELLED:
      return '已执行作废'
    case BEDSIDE_STATUS.PENDING:
      return '未完成'
    default:
      return '—'
  }
}

/** 床旁作业类别码中文（详情页/列表共用）。 */
export function bedsideCategoryLabel(category: string | null | undefined): string {
  switch ((category ?? '').trim().toUpperCase()) {
    case 'MED_ORAL':
      return '口服'
    case 'MED_INJECT':
      return '注射'
    case 'INFUSION':
      return '输液'
    case 'SKIN':
      return '皮试'
    case 'SPECIMEN':
      return '标本采集'
    case 'CARE_OP':
      return '护理治疗'
    case 'CARE_OP_SCAN':
      return '护理治疗·器具'
    default:
      return (category ?? '').trim() || '—'
  }
}

export function bloodCheckTypeLabel(type: string | null | undefined): string {
  switch ((type ?? '').trim().toUpperCase()) {
    case 'ISSUE':
      return '发血核对'
    case 'BEDSIDE':
      return '床旁双人核对'
    default:
      return (type ?? '').trim() || '—'
  }
}

/** 输血核对结论码：-1 待核对 / 1 已核对 / 5 未通过（可重做）/ 2 已取消。 */
export function bloodCheckStatusLabel(status: number | null | undefined): string {
  switch (status) {
    case -1:
      return '待核对'
    case 1:
      return '已核对'
    case 5:
      return '未通过'
    case 2:
      return '已取消'
    default:
      return '—'
  }
}

export function medWorkStatusLabel(status: number | null | undefined): string {
  if (status === BEDSIDE_STATUS.PENDING) return '未执行'
  return bedsideStatusLabel(status)
}

/** 输液：未完成时再看 payload.infusionPhase 区分「待开始 / 输注中 / 已结束」。 */
export function infusionWorkStatusLabel(row: {
  status?: number | null
  payload?: Record<string, unknown> | null
}): string {
  if (row.status !== BEDSIDE_STATUS.PENDING) return bedsideStatusLabel(row.status)
  const phase = String(row.payload?.infusionPhase ?? '').trim().toUpperCase()
  if (phase === 'INFUSING') return '输注中'
  if (phase === 'ENDED') return '已结束'
  return '待开始'
}

/**
 * 当前动作码：详情优先待执行的 nextAction，列表使用 currentAction。
 */
export function currentActionOf(row: { currentAction?: string | null; nextAction?: string | null }): string {
  const current = (row.nextAction ?? row.currentAction ?? '').trim()
  return current ? current.toUpperCase() : ''
}

/** 动作展示名：优先 nextActionName（配置名），否则动作码本身。 */
export function currentActionLabel(
  action: string | null | undefined,
  row?: { nextActionName?: string | null },
): string {
  const name = (row?.nextActionName ?? '').trim()
  if (name) return name
  return (action ?? '').trim() || '—'
}

export function labWorkStatusLabel(status: number | null | undefined): string {
  if (status === BEDSIDE_STATUS.PENDING) return '待采集'
  return bedsideStatusLabel(status)
}

/**
 * 逾期文案：只在未完成（status=-1）且 dueTime 已过时返回，否则空串。
 * 逾期不改后端状态，由列表按 dueTime 实时算，刷新即更新。
 */
export function bedsideOverdueLabel(row: {
  status?: number | null
  dueTime?: string | null
  planTime?: string | null
}): string {
  if (row.status !== BEDSIDE_STATUS.PENDING) return ''
  const raw = (row.dueTime ?? row.planTime ?? '').trim()
  if (!raw) return ''
  const due = new Date(raw).getTime()
  if (Number.isNaN(due)) return ''
  const minutes = Math.floor((Date.now() - due) / 60000)
  if (minutes < 1) return ''
  if (minutes < 60) return `逾期 ${minutes} 分`
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  return rest === 0 ? `逾期 ${hours} 小时` : `逾期 ${hours} 小时${rest} 分`
}
