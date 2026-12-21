import type { NurseTaskItem } from '../api/nurseTasks'
import type { RecordData, SheetConfigData } from '@sheet/core'
import {
  evidenceFormFilled,
  evidenceFormHasData,
  evidenceFormPending,
  evidenceFormsFromPayload,
  parseEvidenceConfig,
  parseEvidenceRecord,
} from './evidenceForms'

/** CARE_RULE / RISK_MEASURE 挂了 evidenceForms 时需交证完成 */
export function isCareEvidenceTask(row: NurseTaskItem): boolean {
  const source = (row.sourceType || '').trim().toUpperCase()
  if (source && source !== 'CARE_RULE' && source !== 'RISK_MEASURE') return false
  return evidenceFormsFromPayload(row.payload).length > 0
}

function forms(row: NurseTaskItem) {
  return evidenceFormsFromPayload(row.payload)
}

export function hasCareEvidenceFilled(row: NurseTaskItem): boolean {
  return forms(row).some((f) => Number(f.status) === 2 && evidenceFormHasData(f))
}

export function careEvidencePending(row: NurseTaskItem) {
  return evidenceFormPending(forms(row))
}

export function careEvidenceFilledForm(row: NurseTaskItem) {
  return evidenceFormFilled(forms(row))
}

export function careEvidenceKey(row: NurseTaskItem): string | null {
  const key = String(careEvidencePending(row)?.key || '').trim()
  return key || null
}

export function parseCareEvidenceConfig(row: NurseTaskItem): SheetConfigData | null {
  return parseEvidenceConfig(careEvidencePending(row)?.config)
}

export function parseCareEvidenceRecord(row: NurseTaskItem): RecordData | null {
  return parseEvidenceRecord(careEvidencePending(row)?.data, true)
}

export function parseCareEvidenceConfigForView(row: NurseTaskItem): SheetConfigData | null {
  return parseEvidenceConfig(careEvidenceFilledForm(row)?.config)
}

export function parseCareEvidenceRecordForView(row: NurseTaskItem): RecordData | null {
  return parseEvidenceRecord(careEvidenceFilledForm(row)?.data, false)
}
