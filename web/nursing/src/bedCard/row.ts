import type { BedPatient } from '../types/bed'
import type { BedCardRow } from '../types/bedCardLayout'

function firstStaffName(list: BedPatient['nurses'] | BedPatient['doctors'] | undefined): string {
  const name = list?.[0]?.name?.trim()
  return name || ''
}

/** 将当前就诊 DTO 摊成开放行（全字符串）；扩展列空着留给 SP/布局预绑 */
export function patientToRow(patient: BedPatient): BedCardRow {
  const dutyNurseName = firstStaffName(patient.nurses)
  const dutyDoctorName = firstStaffName(patient.doctors)
  return {
    id: String(patient.id ?? ''),
    bedNo: String(patient.bedNo ?? ''),
    name: String(patient.name ?? ''),
    age: String(patient.age ?? ''),
    gender: patient.gender === 'female' ? 'female' : 'male',
    cureNo: String(patient.cureNo ?? ''),
    diagnosis: String(patient.diagnosis ?? ''),
    admitDate: String(patient.admitDate ?? ''),
    careLevel: String(patient.careLevel ?? ''),
    careLevelCode: String(patient.careLevelCode ?? ''),
    wardId: String(patient.wardId ?? ''),
    stayStatus: String(patient.stayStatus ?? ''),
    archiveStatus: String(patient.archiveStatus ?? ''),
    insuranceType: String(patient.insuranceType ?? ''),
    skinTest: String(patient.skinTest ?? ''),
    riskTags: String(patient.riskTags ?? ''),
    deptCode: String(patient.deptCode ?? ''),
    deptName: String(patient.deptName ?? ''),
    admitSource: String(patient.admitSource ?? ''),
    dangerLevel: String(patient.dangerLevel ?? ''),
    /** 责护姓名（布局可绑）；展示文案见 dutyNurse */
    dutyNurseName,
    dutyDoctorName,
    dutyNurse: dutyNurseName ? `责护 ${dutyNurseName}` : '',
    dutyDoctor: dutyDoctorName ? `责医 ${dutyDoctorName}` : '',
  }
}

export function rowValue(row: BedCardRow, key: string | undefined): string {
  if (!key) return ''
  const v = row[key]
  if (v == null) return ''
  return String(v).trim()
}

export function isRowEmpty(value: string): boolean {
  return !value
}
