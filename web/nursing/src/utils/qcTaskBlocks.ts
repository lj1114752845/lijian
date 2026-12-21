/**
 * 护理 PC 质控待办：按检查计划 / 不良事件成块分组与块头文案。
 * 纯函数，供 QcTasksView 消费；改分组规则只改此处。
 */
import type { CheckIssueTodo, CheckItemTodo } from '../api/checkIssues'
import type { AdverseActionTodo } from '../api/adverseActions'
import { formatPatientLabel } from './format'
import {
  checkFollowupResultLabel,
  checkIssueReturned,
  checkReturnReason,
  expandCheckItemPendingLines,
  expandCheckPendingLines,
  parseSortTimeMs,
  sortLinesPendingFirst,
  sortPendingFirst,
  type CheckItemPendingLine,
  type CheckPendingLine,
} from './qcCheckLines'
import {
  adverseActionReturned,
  adverseFollowupResultLabel,
  adverseReturnReason,
  expandAdversePendingLines,
  type AdversePendingLine,
} from './qcAdverseLines'

/** 同一问题下的待办行 */
export type CheckIssueGroup = {
  type: 'issue'
  issueId: number
  description: string
  lines: CheckPendingLine[]
  returned: boolean
  returnLabel: string
  returnReason: string
}

/** 同一自查条目下的证据行 */
export type CheckSelfGroup = {
  type: 'self'
  scoreId: number
  itemContent: string
  lines: CheckItemPendingLine[]
}

export type CheckDisplayGroup = CheckIssueGroup | CheckSelfGroup

/** 同一措施下的待办行 */
export type AdverseMeasureGroup = {
  actionId: number
  content: string
  lines: AdversePendingLine[]
  returned: boolean
  returnLabel: string
  returnReason: string
}

/** 列表展示块：检查按计划成块；不良按事件成块 */
export type QcTaskBlock =
  | {
      kind: 'check'
      key: string
      planId: number
      planNo: string
      planTitle: string
      patient: string
      dueDate: string | null
      ward: string
      groups: CheckDisplayGroup[]
    }
  | {
      kind: 'adverse'
      key: string
      eventId: number
      eventNo: string
      eventTitle: string
      patient: string
      dueDate: string | null
      ward: string
      measures: AdverseMeasureGroup[]
    }

export type QcTaskKindFilter = 'all' | 'check' | 'adverse'

export function groupHasPending(g: { lines: Array<{ done: boolean }> }): boolean {
  return g.lines.some((l) => !l.done)
}

export function checkGroupPending(g: CheckDisplayGroup): number {
  return g.lines.filter((l) => !l.done).length
}

export function blockHasPending(b: QcTaskBlock): boolean {
  if (b.kind === 'check') return b.groups.some(groupHasPending)
  return b.measures.some(groupHasPending)
}

function ensureCheckPlanBlock(
  byPlan: Map<number, QcTaskBlock & { kind: 'check' }>,
  out: QcTaskBlock[],
  plan: {
    planId: number
    planNo: string
    planTitle: string
    patient: string
    dueDate: string | null
    ward: string
  },
): QcTaskBlock & { kind: 'check' } {
  let block = byPlan.get(plan.planId)
  if (!block) {
    block = {
      kind: 'check',
      key: `check-plan-${plan.planId}`,
      planId: plan.planId,
      planNo: plan.planNo || '',
      planTitle: plan.planTitle || '',
      patient: plan.patient,
      dueDate: plan.dueDate,
      ward: plan.ward,
      groups: [],
    }
    byPlan.set(plan.planId, block)
    out.push(block)
  }
  return block
}

/** 把检查问题 / 自查 / 不良措施收成待办块列表（未完成优先）。 */
export function buildQcTaskBlocks(input: {
  kindFilter: QcTaskKindFilter
  canCheck: boolean
  canAdverse: boolean
  checkRows: CheckIssueTodo[]
  checkSelfRows: CheckItemTodo[]
  adverseRows: AdverseActionTodo[]
}): QcTaskBlock[] {
  const out: QcTaskBlock[] = []
  if (input.kindFilter !== 'adverse' && input.canCheck) {
    const byPlan = new Map<number, QcTaskBlock & { kind: 'check' }>()
    for (const data of input.checkSelfRows) {
      const lines = sortLinesPendingFirst(expandCheckItemPendingLines(data))
      if (!lines.length) continue
      const block = ensureCheckPlanBlock(byPlan, out, {
        planId: data.planId,
        planNo: data.planNo || '',
        planTitle: data.planTitle || '',
        patient: data.wardName || data.wardCode || '—',
        dueDate: null,
        ward: data.wardName || data.wardCode || '',
      })
      block.groups.push({
        type: 'self',
        scoreId: data.id,
        itemContent: (data.itemContent || '').trim(),
        lines,
      })
    }
    for (const data of input.checkRows) {
      const lines = sortLinesPendingFirst(expandCheckPendingLines(data))
      if (!lines.length) continue
      const block = ensureCheckPlanBlock(byPlan, out, {
        planId: data.planId,
        planNo: data.planNo || '',
        planTitle: data.planTitle || '',
        patient:
          formatPatientLabel(null, null, data.cureNo) ||
          data.wardName ||
          data.wardCode ||
          '—',
        dueDate: data.dueDate,
        ward: data.wardName || data.wardCode || '',
      })
      block.groups.push({
        type: 'issue',
        issueId: data.id,
        description: (data.description || '').trim(),
        lines,
        returned: checkIssueReturned(data),
        returnLabel: checkFollowupResultLabel(data),
        returnReason: checkReturnReason(data),
      })
      if (!block.dueDate && data.dueDate) block.dueDate = data.dueDate
    }
    for (const block of byPlan.values()) {
      block.groups = sortPendingFirst(block.groups, groupHasPending)
    }
  }
  if (input.kindFilter !== 'check' && input.canAdverse) {
    const byEvent = new Map<number, QcTaskBlock & { kind: 'adverse' }>()
    for (const data of input.adverseRows) {
      const lines = sortLinesPendingFirst(expandAdversePendingLines(data))
      if (!lines.length) continue
      const eventId = data.eventId
      let block = byEvent.get(eventId)
      if (!block) {
        block = {
          kind: 'adverse',
          key: `adverse-event-${eventId}`,
          eventId,
          eventNo: data.eventNo || '',
          eventTitle: data.eventTitle || '',
          patient:
            formatPatientLabel(data.bedNo, data.patientName, data.cureNo) ||
            data.wardCode ||
            '—',
          dueDate: data.dueDate,
          ward: data.wardCode || '',
          measures: [],
        }
        byEvent.set(eventId, block)
        out.push(block)
      }
      block.measures.push({
        actionId: data.id,
        content: (data.content || '').trim(),
        lines,
        returned: adverseActionReturned(data),
        returnLabel: adverseFollowupResultLabel(data),
        returnReason: adverseReturnReason(data),
      })
      if (!block.dueDate && data.dueDate) block.dueDate = data.dueDate
    }
    for (const block of byEvent.values()) {
      block.measures = sortPendingFirst(block.measures, groupHasPending, (g) => g.actionId)
    }
  }
  return sortPendingFirst(out, blockHasPending, (b) => {
    if (b.kind === 'check') {
      const due = parseSortTimeMs(b.dueDate)
      return due || b.planId
    }
    const due = parseSortTimeMs(b.dueDate)
    return due || b.eventId
  })
}

export function countQcTaskPending(blocks: QcTaskBlock[]): number {
  return blocks.reduce((n, b) => {
    if (b.kind === 'check') {
      return n + b.groups.reduce((m, g) => m + checkGroupPending(g), 0)
    }
    return n + b.measures.reduce((m, g) => m + g.lines.filter((l) => !l.done).length, 0)
  }, 0)
}

export function checkBlockHead(b: Extract<QcTaskBlock, { kind: 'check' }>): string {
  return `${b.planNo} ${b.planTitle}`.trim() || '检查计划'
}

export function checkBlockSelfCount(b: Extract<QcTaskBlock, { kind: 'check' }>): number {
  return b.groups.filter((g) => g.type === 'self').length
}

export function checkBlockIssueCount(b: Extract<QcTaskBlock, { kind: 'check' }>): number {
  return b.groups.filter((g) => g.type === 'issue').length
}

export function checkBlockMeta(b: Extract<QcTaskBlock, { kind: 'check' }>): string {
  const lineCount = b.groups.reduce((n, g) => n + g.lines.length, 0)
  const pending = b.groups.reduce((n, g) => n + checkGroupPending(g), 0)
  const allDone = lineCount > 0 && pending === 0
  const parts: string[] = []
  const selfCount = checkBlockSelfCount(b)
  const issueCount = checkBlockIssueCount(b)
  if (selfCount) parts.push(`${selfCount} 项自查`)
  if (issueCount) parts.push(`${issueCount} 项问题`)
  const progress = allDone
    ? `${parts.join(' · ') || '待办'} · 已全部完成`
    : `${parts.join(' · ') || '待办'} · ${pending}/${lineCount} 待办`
  return [
    b.patient,
    b.ward && b.patient !== b.ward ? b.ward : '',
    b.dueDate ? `完成日 ${b.dueDate}` : '',
    progress,
  ]
    .filter(Boolean)
    .join(' · ')
}

export function checkBlockAllDone(b: Extract<QcTaskBlock, { kind: 'check' }>): boolean {
  const lineCount = b.groups.reduce((n, g) => n + g.lines.length, 0)
  return lineCount > 0 && b.groups.every((g) => checkGroupPending(g) === 0)
}

export function checkBlockKindLabel(b: Extract<QcTaskBlock, { kind: 'check' }>): string {
  const selfCount = checkBlockSelfCount(b)
  const issueCount = checkBlockIssueCount(b)
  if (selfCount && !issueCount) return '质控检查:病区自查'
  if (selfCount && issueCount) return '质控检查:检查与自查'
  return '质控检查:检查整改'
}

export function adverseBlockHead(b: Extract<QcTaskBlock, { kind: 'adverse' }>): string {
  return `${b.eventNo} ${b.eventTitle}`.trim() || '不良事件'
}

export function adverseBlockMeta(b: Extract<QcTaskBlock, { kind: 'adverse' }>): string {
  const lineCount = b.measures.reduce((n, g) => n + g.lines.length, 0)
  const pending = b.measures.reduce((n, g) => n + g.lines.filter((l) => !l.done).length, 0)
  const allDone = lineCount > 0 && pending === 0
  return [
    b.patient,
    b.ward && b.patient !== b.ward ? b.ward : '',
    b.dueDate ? `完成日 ${b.dueDate}` : '',
    allDone
      ? `${b.measures.length} 项措施 · 已全部完成`
      : `${b.measures.length} 项措施 · ${pending}/${lineCount} 待办`,
  ]
    .filter(Boolean)
    .join(' · ')
}

export function adverseBlockAllDone(b: Extract<QcTaskBlock, { kind: 'adverse' }>): boolean {
  const lines = b.measures.flatMap((g) => g.lines)
  return lines.length > 0 && lines.every((l) => l.done)
}
