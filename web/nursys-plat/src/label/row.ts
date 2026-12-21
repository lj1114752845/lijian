import { patientToRow } from '../bedCard/row'
import type { BedPatient } from '../types/bed'
import type { LabelRow } from '../types/labelLayout'

export function patientToLabelRow(patient: BedPatient): LabelRow {
  const row = patientToRow(patient) as LabelRow
  row.patientId = String(patient.patientId ?? '')
  row.genderText = patient.gender === 'female' ? '女' : '男'
  return row
}

export function rowValue(row: LabelRow, key: string | undefined): string {
  if (!key) return ''
  const v = row[key]
  if (v == null) return ''
  return String(v).trim()
}

export function isRowEmpty(value: string): boolean {
  return !value
}
