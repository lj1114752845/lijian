import type { AdverseActionTodo, AdverseEvidenceForm } from '../api/adverseActions'
import type { NurseTaskItem } from '../api/nurseTasks'
import { adverseActionTodoAsTaskRow } from './qcTodoAsTask'
import { QC_WORK_STATUS, qcTodoIsActive } from './qcWorkStatus'

export type AdverseLineKind = 'CONFIRM' | 'EVIDENCE'

export interface AdversePendingLine {
  key: string
  kind: AdverseLineKind
  title: string
  todo: AdverseActionTodo
  evidence?: AdverseEvidenceForm
  /** 已交证或措施已 DONE，列表仍展示但不可再执行 */
  done: boolean
}

function evidenceDone(form: AdverseEvidenceForm): boolean {
  return Number(form.status) === 2 || !!form.done
}

/**
 * 一条措施拆成证据/确认行；已完成证据与 DONE 措施仍保留可见。
 */
export function expandAdversePendingLines(todo: AdverseActionTodo): AdversePendingLine[] {
  const status = todo.status
  if (!qcTodoIsActive(status)) return []
  const actionDone = status === QC_WORK_STATUS.DONE
  const forms = todo.evidenceForms || []
  if (forms.length) {
    return forms.map((form) => {
      const name = (form.name || '').trim() || '完成证据'
      return {
        key: `adverse-${todo.id}-EVIDENCE-${form.key}`,
        kind: 'EVIDENCE' as const,
        title: name,
        todo,
        evidence: form,
        done: actionDone || evidenceDone(form),
      }
    })
  }
  return [
    {
      key: `adverse-${todo.id}-CONFIRM`,
      kind: 'CONFIRM',
      title: (todo.content || '').trim() || '确认完成',
      todo,
      done: actionDone,
    },
  ]
}

export function adverseLineAsTaskRow(line: AdversePendingLine): NurseTaskItem {
  const base = adverseActionTodoAsTaskRow(line.todo)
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

export function adverseLineNeedsEvidence(line: AdversePendingLine): boolean {
  return line.kind === 'EVIDENCE' && !line.done
}

export function adverseLineRunnable(line: AdversePendingLine): boolean {
  return !line.done
}

/** 追踪「部分有效/无效」打回后 reopen，仍带 followupResult + note。 */
export function adverseActionReturned(todo: AdverseActionTodo): boolean {
  const result = (todo.followupResult || '').trim().toUpperCase()
  return result === 'PARTIAL' || result === 'INEFFECTIVE'
}

export function adverseFollowupResultLabel(todo: AdverseActionTodo): string {
  const result = (todo.followupResult || '').trim().toUpperCase()
  if (result === 'PARTIAL') return '部分有效'
  if (result === 'INEFFECTIVE') return '无效'
  return ''
}

export function adverseReturnReason(todo: AdverseActionTodo): string {
  return (todo.followupNote || '').trim()
}
