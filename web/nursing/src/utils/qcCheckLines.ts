import type { CheckEvidenceForm, CheckIssueTodo, CheckItemTodo } from '../api/checkIssues'
import type { NurseTaskItem } from '../api/nurseTasks'
import { checkIssueTodoAsTaskRow, checkItemTodoAsTaskRow } from './qcTodoAsTask'
import { QC_WORK_STATUS, qcTodoIsActive } from './qcWorkStatus'

export type CheckLineKind = 'CONFIRM' | 'EVIDENCE'

export interface CheckPendingLine {
  key: string
  kind: CheckLineKind
  title: string
  todo: CheckIssueTodo
  evidence?: CheckEvidenceForm
  /** 已交证或问题 DONE，列表仍展示但不可再执行 */
  done: boolean
}

export interface CheckItemPendingLine {
  key: string
  kind: CheckLineKind
  title: string
  todo: CheckItemTodo
  evidence?: CheckEvidenceForm
  done: boolean
}

function evidenceDone(form: CheckEvidenceForm): boolean {
  return Number(form.status) === 2 || !!form.done
}

/**
 * 一条检查问题拆成证据/确认行；已完成证据与 DONE 问题仍保留可见。
 */
export function expandCheckPendingLines(todo: CheckIssueTodo): CheckPendingLine[] {
  const status = todo.status
  if (!qcTodoIsActive(status)) return []
  const issueDone = status === QC_WORK_STATUS.DONE
  const forms = todo.evidenceForms || []
  if (forms.length) {
    return forms.map((form) => {
      const name = (form.name || '').trim() || '完成证据'
      return {
        key: `check-${todo.id}-EVIDENCE-${form.key}`,
        kind: 'EVIDENCE' as const,
        title: name,
        todo,
        evidence: form,
        done: issueDone || evidenceDone(form),
      }
    })
  }
  return [
    {
      key: `check-${todo.id}-CONFIRM`,
      kind: 'CONFIRM',
      title: (todo.description || '').trim() || '确认完成',
      todo,
      done: issueDone,
    },
  ]
}

/** 自查条目拆成证据行（无证据表则不展示）。 */
export function expandCheckItemPendingLines(todo: CheckItemTodo): CheckItemPendingLine[] {
  const status = todo.status
  if (!qcTodoIsActive(status)) return []
  const itemDone = status === QC_WORK_STATUS.DONE
  const forms = todo.evidenceForms || []
  if (!forms.length) return []
  return forms.map((form) => {
    const name = (form.name || '').trim() || '完成证据'
    return {
      key: `check-item-${todo.id}-EVIDENCE-${form.key}`,
      kind: 'EVIDENCE' as const,
      title: name,
      todo,
      evidence: form,
      done: itemDone || evidenceDone(form),
    }
  })
}

export function checkLineAsTaskRow(line: CheckPendingLine): NurseTaskItem {
  const base = checkIssueTodoAsTaskRow(line.todo)
  if (line.kind === 'EVIDENCE' && line.evidence) {
    const form = line.evidence
    return {
      ...base,
      title: line.title,
      sourceRefId: `${line.todo.id}:EVIDENCE:${form.key}`,
      payload: {
        ...base.payload,
        lineKind: 'EVIDENCE',
        lineName: line.title,
        evidenceKey: form.key,
        evidenceConfig: form.config,
        evidenceData: form.data ?? null,
      },
    }
  }
  return {
    ...base,
    title: line.title,
    sourceRefId: `${line.todo.id}:CONFIRM`,
    payload: {
      ...base.payload,
      lineKind: 'CONFIRM',
      lineName: line.title,
      evidenceKey: null,
      evidenceConfig: null,
      evidenceData: null,
      evidenceForms: [],
    },
  }
}

export function checkItemLineAsTaskRow(line: CheckItemPendingLine): NurseTaskItem {
  const base = checkItemTodoAsTaskRow(line.todo)
  if (line.kind === 'EVIDENCE' && line.evidence) {
    const form = line.evidence
    return {
      ...base,
      title: line.title,
      sourceRefId: `${line.todo.id}:EVIDENCE:${form.key}`,
      payload: {
        ...base.payload,
        lineKind: 'EVIDENCE',
        lineName: line.title,
        evidenceKey: form.key,
        evidenceConfig: form.config,
        evidenceData: form.data ?? null,
      },
    }
  }
  return {
    ...base,
    title: line.title,
    sourceRefId: `${line.todo.id}:CONFIRM`,
    payload: {
      ...base.payload,
      lineKind: 'CONFIRM',
      lineName: line.title,
      evidenceKey: null,
      evidenceConfig: null,
      evidenceData: null,
      evidenceForms: [],
    },
  }
}

export function checkLineNeedsEvidence(line: CheckPendingLine | CheckItemPendingLine): boolean {
  return line.kind === 'EVIDENCE' && !line.done
}

export function checkLineRunnable(line: CheckPendingLine | CheckItemPendingLine): boolean {
  return !line.done
}

/** 追踪「无效」打回后 reopen，仍带 followupResult + note。 */
export function checkIssueReturned(todo: CheckIssueTodo): boolean {
  const result = (todo.followupResult || '').trim().toUpperCase()
  return result === 'INEFFECTIVE'
}

export function checkFollowupResultLabel(todo: CheckIssueTodo): string {
  const result = (todo.followupResult || '').trim().toUpperCase()
  if (result === 'INEFFECTIVE') return '无效'
  if (result === 'EFFECTIVE') return '有效'
  return (todo.followupResultLabel || '').trim()
}

export function checkReturnReason(todo: CheckIssueTodo): string {
  return (todo.followupNote || '').trim()
}

/**
 * 未完成优先；同态按时间近→远（timeMs 越大越靠前）；再同态保持原序。
 */
export function sortPendingFirst<T>(
  items: T[],
  hasPending: (item: T) => boolean,
  timeMs?: (item: T) => number,
): T[] {
  return items
    .map((item, index) => ({
      item,
      index,
      pending: hasPending(item),
      t: timeMs ? timeMs(item) : 0,
    }))
    .sort((a, b) => {
      if (a.pending !== b.pending) return a.pending ? -1 : 1
      if (timeMs && a.t !== b.t) return b.t - a.t
      return a.index - b.index
    })
    .map((x) => x.item)
}

export function sortLinesPendingFirst<T extends { done: boolean }>(lines: T[]): T[] {
  return sortPendingFirst(lines, (l) => !l.done)
}

/** 解析业务日/时间；无效为 0。 */
export function parseSortTimeMs(raw: string | null | undefined): number {
  const s = (raw || '').trim()
  if (!s) return 0
  const t = Date.parse(s.includes('T') || s.includes(' ') ? s : `${s}T00:00:00`)
  return Number.isFinite(t) ? t : 0
}
