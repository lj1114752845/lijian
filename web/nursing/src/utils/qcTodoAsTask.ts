import type { NurseTaskItem } from '../api/nurseTasks'
import { NURSE_TASK_STATUS } from './nurseTaskStatus'
import { QC_WORK_STATUS } from './qcWorkStatus'
import type { AdverseActionTodo, AdverseEvidenceForm } from '../api/adverseActions'
import type { CheckEvidenceForm, CheckIssueTodo, CheckItemTodo } from '../api/checkIssues'

function parseMaybe(v: unknown): unknown {
  if (typeof v !== 'string') return v
  try {
    return JSON.parse(v)
  } catch {
    return v
  }
}

function mapForms(forms: Array<AdverseEvidenceForm | CheckEvidenceForm> | undefined) {
  return (forms || []).map((f) => ({
    key: f.key,
    name: f.name,
    config: parseMaybe(f.config),
    data: f.data ? parseMaybe(f.data) : null,
    status: f.status ?? 0,
    labels: 'labels' in f ? f.labels : undefined,
  }))
}

/**
 * 检查整改待办 → 交证弹窗所需行形态（仅前端 UI 适配）。
 * 完成走质控接口，不是护理任务；sourceType/taskType 为弹窗协议字段。
 */
export function checkIssueTodoAsTaskRow(todo: CheckIssueTodo): NurseTaskItem {
  const forms = todo.evidenceForms || []
  const pending = forms.find((f) => Number(f.status) !== 2) || forms[0]
  const hasEvidence = forms.length > 0
  return {
    id: `check-issue-${todo.id}`,
    taskType: 'qc_check',
    title: todo.description || '检查整改',
    content: todo.description,
    status: todo.status === QC_WORK_STATUS.DONE ? NURSE_TASK_STATUS.DONE : NURSE_TASK_STATUS.PENDING,
    patientId: '',
    cureNo: todo.cureNo || '',
    wardCode: todo.wardCode,
    sourceType: 'CHECK_ISSUE',
    sourceRefId: hasEvidence && pending ? `${todo.id}:EVIDENCE:${pending.key}` : `${todo.id}:CONFIRM`,
    payload: {
      issueId: todo.id,
      planId: todo.planId,
      planNo: todo.planNo,
      planTitle: todo.planTitle,
      issueDescription: todo.description,
      severity: todo.severity,
      severityLabel: todo.severityLabel,
      lineKind: hasEvidence ? 'EVIDENCE' : 'CONFIRM',
      evidenceKey: pending?.key ?? null,
      evidenceConfig: pending?.config ?? null,
      evidenceData: pending?.data ? parseMaybe(pending.data) : null,
      evidenceForms: mapForms(forms),
      returnReason: todo.followupNote,
    },
  } as NurseTaskItem
}

/**
 * 不良措施待办 → 交证弹窗所需行形态（仅前端 UI 适配）。
 * 完成走质控接口，不是护理任务；sourceType/taskType 为弹窗协议字段。
 */
export function adverseActionTodoAsTaskRow(todo: AdverseActionTodo): NurseTaskItem {
  const forms = todo.evidenceForms || []
  const pending = forms.find((f) => Number(f.status) !== 2) || forms[0]
  const hasEvidence = forms.length > 0
  return {
    id: `adverse-action-${todo.id}`,
    taskType: 'qc_adverse',
    title: todo.content || '整改措施',
    content: todo.content,
    status: todo.status === QC_WORK_STATUS.DONE ? NURSE_TASK_STATUS.DONE : NURSE_TASK_STATUS.PENDING,
    patientId: '',
    cureNo: (todo.cureNo || '').trim(),
    wardCode: todo.wardCode,
    bedNo: todo.bedNo,
    patientName: todo.patientName,
    sourceType: 'ADVERSE_ACTION',
    sourceRefId: hasEvidence && pending ? `${todo.id}:EVIDENCE:${pending.key}` : `${todo.id}:CONFIRM`,
    payload: {
      actionId: todo.id,
      actionContent: todo.content,
      eventId: todo.eventId,
      eventNo: todo.eventNo,
      eventTitle: todo.eventTitle,
      lineKind: hasEvidence ? 'EVIDENCE' : 'CONFIRM',
      evidenceKey: pending?.key ?? null,
      evidenceConfig: pending?.config ?? null,
      evidenceData: pending?.data ? parseMaybe(pending.data) : null,
      evidenceForms: mapForms(forms),
      returnReason: todo.followupNote,
    },
  } as NurseTaskItem
}

/**
 * 自查条目待办 → 交证弹窗行（sourceType=CHECK_ITEM，complete 走 check-scores）。
 */
export function checkItemTodoAsTaskRow(todo: CheckItemTodo): NurseTaskItem {
  const forms = todo.evidenceForms || []
  const pending = forms.find((f) => Number(f.status) !== 2) || forms[0]
  const hasEvidence = forms.length > 0
  return {
    id: `check-item-${todo.id}`,
    taskType: 'qc_check',
    title: todo.itemContent || '自查项',
    content: todo.itemContent,
    status: todo.status === QC_WORK_STATUS.DONE ? NURSE_TASK_STATUS.DONE : NURSE_TASK_STATUS.PENDING,
    patientId: '',
    cureNo: '',
    wardCode: todo.wardCode,
    sourceType: 'CHECK_ITEM',
    sourceRefId: hasEvidence && pending ? `${todo.id}:EVIDENCE:${pending.key}` : `${todo.id}:CONFIRM`,
    payload: {
      scoreId: todo.id,
      planId: todo.planId,
      planNo: todo.planNo,
      planTitle: todo.planTitle,
      itemId: todo.itemId,
      itemName: todo.itemContent,
      lineKind: hasEvidence ? 'EVIDENCE' : 'CONFIRM',
      evidenceKey: pending?.key ?? null,
      evidenceConfig: pending?.config ?? null,
      evidenceData: pending?.data ? parseMaybe(pending.data) : null,
      evidenceForms: mapForms(forms),
    },
  } as NurseTaskItem
}

export function checkIssueNeedsEvidence(todo: CheckIssueTodo): boolean {
  return (todo.evidenceForms?.length ?? 0) > 0
}

export function adverseActionNeedsEvidence(todo: AdverseActionTodo): boolean {
  return (todo.evidenceForms?.length ?? 0) > 0
}
