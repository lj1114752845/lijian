import type { NurseTaskItem } from '../api/nurseTasks'
import {
  completeMyCheckIssue,
  completeMyCheckScore,
  type CompleteCheckIssueBody,
} from '../api/checkIssues'
import type { RecordData, SheetConfigData } from '@sheet/core'
import { asEditableEvidenceRecord } from './qcAdverseTask'

export function isQcCheckTask(row: { taskType?: string | null }): boolean {
  return (row.taskType ?? '').trim().toLowerCase() === 'qc_check'
}

/** CHECK_ISSUE / CHECK_ITEM 来源的证据或确认行（检查无文书）。 */
export function isQcCheckLine(row: NurseTaskItem): boolean {
  const src = (row.sourceType || '').trim().toUpperCase()
  if (src !== 'CHECK_ISSUE' && src !== 'CHECK_ITEM') return false
  return isQcCheckTask(row)
}

export function isQcCheckItemLine(row: NurseTaskItem): boolean {
  return (row.sourceType || '').trim().toUpperCase() === 'CHECK_ITEM'
}

export function isQcCheckIssueLine(row: NurseTaskItem): boolean {
  return (row.sourceType || '').trim().toUpperCase() === 'CHECK_ISSUE'
}

/** source_ref_id 首段或 payload → 问题 id / 得分 id */
export function qcCheckRefId(row: NurseTaskItem): number | null {
  const ref = String(row.sourceRefId ?? '').trim()
  if (ref) {
    const head = Number(ref.split(':')[0])
    if (Number.isFinite(head) && head > 0) return head
  }
  if (isQcCheckItemLine(row)) {
    const raw = row.payload?.scoreId
    const n = typeof raw === 'number' ? raw : Number(String(raw ?? '').trim())
    if (Number.isFinite(n) && n > 0) return n
  } else {
    const raw = row.payload?.issueId
    const n = typeof raw === 'number' ? raw : Number(String(raw ?? '').trim())
    if (Number.isFinite(n) && n > 0) return n
  }
  return null
}

export function qcCheckEvidenceKey(row: NurseTaskItem): string | null {
  const fromPayload = String(row.payload?.evidenceKey || '').trim()
  if (fromPayload) return fromPayload
  const parts = String(row.sourceRefId || '').split(':')
  if ((parts[1] || '').trim() === 'EVIDENCE') {
    const key = (parts[2] || '').trim()
    return key || null
  }
  return null
}

export function qcCheckLineKind(row: NurseTaskItem): string {
  const fromPayload = String(row.payload?.lineKind || '').trim()
  if (fromPayload) return fromPayload
  const parts = String(row.sourceRefId || '').split(':')
  return (parts[1] || '').trim() || 'CONFIRM'
}

export function parseQcCheckEvidenceConfig(row: NurseTaskItem): SheetConfigData | null {
  const raw = row.payload?.evidenceConfig
  if (typeof raw !== 'string' || !raw.trim()) return null
  try {
    const cfg = JSON.parse(raw) as SheetConfigData
    if (!cfg || !Array.isArray(cfg.items)) return null
    return cfg
  } catch {
    return null
  }
}

function parseQcCheckEvidenceRecordRaw(row: NurseTaskItem): RecordData | null {
  const raw = row.payload?.evidenceData
  if (raw == null) return null
  if (typeof raw === 'string') {
    const text = raw.trim()
    if (!text) return null
    try {
      const obj = JSON.parse(text) as RecordData
      return obj && typeof obj === 'object' ? obj : null
    } catch {
      return null
    }
  }
  if (typeof raw === 'object') return raw as RecordData
  return null
}

/** 交证填写：归档 status=2 预填时改回草稿。 */
export function parseQcCheckEvidenceRecord(row: NurseTaskItem): RecordData | null {
  const parsed = parseQcCheckEvidenceRecordRaw(row)
  if (!parsed) return null
  if (!parsed.record) return parsed
  return asEditableEvidenceRecord(parsed)
}

/** 完成后只读查看：保留归档状态。 */
export function parseQcCheckEvidenceRecordForView(row: NurseTaskItem): RecordData | null {
  return parseQcCheckEvidenceRecordRaw(row)
}

/** 已完成证据行且 payload 带 evidenceData（含列表回填）。 */
export function hasQcCheckEvidenceFilled(row: NurseTaskItem): boolean {
  if (!isQcCheckLine(row) || qcCheckLineKind(row) !== 'EVIDENCE') return false
  return parseQcCheckEvidenceRecordRaw(row) != null
}

/** payload.planId → 自查任务按计划成组。 */
export function qcCheckPlanId(row: NurseTaskItem): number | null {
  const raw = row.payload?.planId
  const n = typeof raw === 'number' ? raw : Number(String(raw ?? '').trim())
  return Number.isFinite(n) && n > 0 ? n : null
}

/** 组头正文：自查/整改均按计划标题（同计划合成一组）。 */
export function qcCheckGroupContent(row: NurseTaskItem): string {
  if (isQcCheckItemLine(row) || isQcCheckIssueLine(row)) {
    const planTitle = String(row.payload?.planTitle ?? '').trim()
    if (planTitle) return planTitle
    const planNo = String(row.payload?.planNo ?? '').trim()
    if (planNo) return planNo
    return isQcCheckItemLine(row) ? '自查计划' : '检查整改'
  }
  return qcCheckIssueDescription(row)
}

/** 检查整改：关联条目 */
export function qcCheckRelatedItem(row: NurseTaskItem): string {
  if (isQcCheckItemLine(row)) return '—'
  const text = String(row.payload?.itemContent ?? '').trim()
  return text || '—'
}

/** 检查整改：严重程度 */
export function qcCheckSeverityLabel(row: NurseTaskItem): string {
  if (isQcCheckItemLine(row)) return '—'
  const label = String(row.payload?.severityLabel ?? '').trim()
  if (label) return label
  const code = String(row.payload?.severity ?? '').trim().toUpperCase()
  if (code === 'MINOR') return '一般'
  if (code === 'MAJOR') return '较重'
  if (code === 'CRITICAL') return '严重'
  return code || '—'
}

/** 检查整改行摘要：关联条目 · 问题描述 · 严重程度 */
export function qcCheckIssueBrief(row: NurseTaskItem): string {
  if (isQcCheckItemLine(row)) return ''
  const fromPayload = String(row.payload?.issueBrief ?? '').trim()
  if (fromPayload) return fromPayload
  const desc = qcCheckIssueDescription(row) || '—'
  return `关联条目：${qcCheckRelatedItem(row)} · 问题描述：${desc} · 严重程度：${qcCheckSeverityLabel(row)}`
}

export function qcCheckIssueDescription(row: NurseTaskItem): string {
  // 自查：优先条目名（勿把计划标题当问题描述）
  if (isQcCheckItemLine(row)) {
    const itemName = String(row.payload?.itemName ?? '').trim()
    if (itemName) return itemName
  }
  const fromPayload = String(row.payload?.issueDescription ?? '').trim()
  const planTitle = String(row.payload?.planTitle ?? '').trim()
  if (fromPayload && !(isQcCheckItemLine(row) && planTitle && fromPayload === planTitle)) {
    return fromPayload
  }
  if (isQcCheckItemLine(row)) {
    const content = String(row.content ?? '').trim()
    // content 可能是「条目名 · 证据标签」；取首段
    const head = content.split('·')[0]?.trim() || content
    if (head) return head
    return '自查项'
  }
  const content = String(row.content ?? '').trim()
  if (content) return content
  return String(row.title ?? '').trim() || '检查整改'
}

/** 组内行标题：自查优先条目名；同条目多证据时附带证据名。 */
export function qcCheckOriginalLineTitle(row: NurseTaskItem): string {
  if (isQcCheckItemLine(row)) {
    const itemName = String(row.payload?.itemName ?? '').trim()
    const lineName = String(row.payload?.lineName ?? '').trim()
    if (itemName && lineName && lineName !== itemName) return `${itemName} · ${lineName}`
    if (itemName) return itemName
    if (lineName) return lineName
  }
  const lineName = String(row.payload?.lineName ?? '').trim()
  if (lineName) return lineName
  const title = String(row.title ?? '').trim()
  if (title) return title
  const kind = qcCheckLineKind(row)
  if (kind === 'CONFIRM') return '确认完成'
  return '子项'
}

export async function completeQcCheckTask(
  row: NurseTaskItem,
  body: CompleteCheckIssueBody = {},
): Promise<void> {
  const id = qcCheckRefId(row)
  if (id == null) {
    throw new Error(isQcCheckItemLine(row) ? '自查条目编号缺失' : '检查问题编号缺失')
  }
  if (isQcCheckItemLine(row)) {
    await completeMyCheckScore(id, body)
  } else {
    await completeMyCheckIssue(id, body)
  }
}
