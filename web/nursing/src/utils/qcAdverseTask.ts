import type { NurseTaskItem } from '../api/nurseTasks'
import {
  completeMyAdverseAction,
  type CompleteAdverseActionBody,
} from '../api/adverseActions'
import type { RecordData, SheetConfigData } from '@sheet/core'

export function isQcAdverseTask(row: { taskType?: string | null }): boolean {
  return (row.taskType ?? '').trim().toLowerCase() === 'qc_adverse'
}

/** source_ref_id（`8` / `8:EVIDENCE:1`）或 payload.actionId → 措施 id */
export function qcAdverseActionId(row: NurseTaskItem): number | null {
  const ref = String(row.sourceRefId ?? '').trim()
  if (ref) {
    const head = Number(ref.split(':')[0])
    if (Number.isFinite(head) && head > 0) return head
  }
  const raw = row.payload?.actionId
  const fromPayload = typeof raw === 'number' ? raw : Number(String(raw ?? '').trim())
  if (Number.isFinite(fromPayload) && fromPayload > 0) return fromPayload
  return null
}

export function qcAdverseEvidenceKey(row: NurseTaskItem): string | null {
  const fromPayload = String(row.payload?.evidenceKey || '').trim()
  if (fromPayload) return fromPayload
  const parts = String(row.sourceRefId || '').split(':')
  if ((parts[1] || '').trim() === 'EVIDENCE') {
    const key = (parts[2] || '').trim()
    return key || null
  }
  return null
}

export function parseQcAdverseEvidenceConfig(row: NurseTaskItem): SheetConfigData | null {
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

/** 打回再改：归档 status=2 会锁 SheetForm，预填时一律改回草稿 1。 */
export function asEditableEvidenceRecord(raw: RecordData): RecordData {
  return {
    ...raw,
    record: {
      ...raw.record,
      status: 1,
    },
  }
}

/**
 * payload.evidenceData → RecordData。
 * @param forEdit 交证/打回再填时改回草稿 status=1；只读查看保留原 status。
 */
export function parseQcAdverseEvidenceRecord(
  row: NurseTaskItem,
  forEdit = true,
): RecordData | null {
  const raw = row.payload?.evidenceData
  if (raw == null) return null
  let parsed: RecordData | null = null
  if (typeof raw === 'string') {
    const text = raw.trim()
    if (!text) return null
    try {
      const obj = JSON.parse(text) as RecordData
      parsed = obj && typeof obj === 'object' ? obj : null
    } catch {
      return null
    }
  } else if (typeof raw === 'object') {
    parsed = raw as RecordData
  }
  if (!parsed?.record) return parsed
  return forEdit ? asEditableEvidenceRecord(parsed) : parsed
}

/** 打回原因：只认 payload.returnReason。 */
export function qcAdverseReturnReason(row: NurseTaskItem): string | null {
  const text = String(row.payload?.returnReason ?? '').trim()
  return text || null
}

/** 子行原名称（不含打回文案）。 */
export function qcAdverseOriginalLineTitle(row: NurseTaskItem): string {
  const lineName = String(row.payload?.lineName ?? '').trim()
  if (lineName) return lineName
  const title = String(row.title ?? '').trim()
  if (title) return title
  const kind = String(row.payload?.lineKind || '').trim() || String(row.sourceRefId || '').split(':')[1] || ''
  if (kind === 'CONFIRM') return '确认完成'
  const content = String(row.content ?? '').trim()
  if (content && !/^打回[:：]/.test(content)) return content
  return '子措施'
}

/** 措施组原标题（不含打回文案）。 */
export function qcAdverseOriginalActionContent(row: NurseTaskItem): string {
  const fromPayload = String(row.payload?.actionContent ?? '').trim()
  if (fromPayload) return fromPayload
  const content = String(row.content ?? '').trim()
  if (content && !/^打回[:：]/.test(content)) return content
  const title = String(row.title ?? '').trim()
  return title || '整改措施'
}

export async function completeQcAdverseTask(
  row: NurseTaskItem,
  body: CompleteAdverseActionBody = {},
): Promise<void> {
  const actionId = qcAdverseActionId(row)
  if (actionId == null) {
    throw new Error('整改措施编号缺失')
  }
  await completeMyAdverseAction(actionId, {
    evidenceKey: body.evidenceKey ?? qcAdverseEvidenceKey(row),
    evidenceData: body.evidenceData ?? null,
  })
}

export type { RecordData, SheetConfigData }
