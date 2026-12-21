import type { RecordData, SheetConfigData } from '@sheet/core'
import { asEditableEvidenceRecord } from './qcAdverseTask'

/** 任务 payload.evidenceForms 单行（护理交证 / 高危共用） */
export type EvidenceFormRow = {
  key?: string
  name?: string
  config?: unknown
  data?: unknown
  status?: number
}

export function evidenceFormsFromPayload(
  payload: Record<string, unknown> | null | undefined,
): EvidenceFormRow[] {
  const raw = payload?.evidenceForms
  if (!Array.isArray(raw)) return []
  return raw as EvidenceFormRow[]
}

export function evidenceFormHasData(f: EvidenceFormRow | null | undefined): boolean {
  if (!f) return false
  const raw = f.data
  if (raw == null) return false
  if (typeof raw === 'string') return raw.trim().length > 0
  if (typeof raw === 'object') return true
  return false
}

export function evidenceFormPending(forms: EvidenceFormRow[]): EvidenceFormRow | null {
  const open = forms.find((f) => Number(f.status) !== 2 || !evidenceFormHasData(f))
  return open || forms[0] || null
}

export function evidenceFormFilled(forms: EvidenceFormRow[]): EvidenceFormRow | null {
  const done = forms.find((f) => Number(f.status) === 2 && evidenceFormHasData(f))
  if (done) return done
  return forms.find((f) => evidenceFormHasData(f)) || null
}

export function parseEvidenceConfig(raw: unknown): SheetConfigData | null {
  if (raw == null) return null
  try {
    const cfg = (typeof raw === 'string' ? JSON.parse(raw) : raw) as SheetConfigData
    if (!cfg || !Array.isArray(cfg.items)) return null
    return cfg
  } catch {
    return null
  }
}

export function parseEvidenceRecord(raw: unknown, editable: boolean): RecordData | null {
  if (raw == null) return null
  let parsed: RecordData | null = null
  if (typeof raw === 'string') {
    const text = raw.trim()
    if (!text) return null
    try {
      parsed = JSON.parse(text) as RecordData
    } catch {
      return null
    }
  } else if (typeof raw === 'object') {
    parsed = raw as RecordData
  }
  if (!parsed) return null
  if (!editable || !parsed.record) return parsed
  return asEditableEvidenceRecord(parsed)
}
