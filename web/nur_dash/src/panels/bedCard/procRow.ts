import type { BedCardRow } from './layout/types'

/** 读契约列；缺列或空串 → ''（契约见 bed-procedures-mysql.sql） */
function col(row: Record<string, string>, key: string): string {
  const v = row[key]
  return v != null ? String(v).trim() : ''
}

/** 存过开放列 → 床卡行（只认 usp_bed_board_list 契约列名） */
export function mapProcRowToBedCard(row: Record<string, string>): BedCardRow {
  const sex = col(row, 'sex')
  let gender = ''
  if (sex === '女') gender = 'female'
  else if (sex === '男') gender = 'male'

  const inTime = col(row, 'in_time')
  const nurseLevel = col(row, 'nurse_level')

  return {
    bedNo: col(row, 'bed_no'),
    name: col(row, 'patient_name'),
    age: col(row, 'age_text'),
    gender,
    cureNo: col(row, 'cure_no'),
    diagnosis: col(row, 'main_diag'),
    admitDate: inTime.length >= 10 ? inTime.slice(0, 10) : inTime,
    careLevel: nurseLevel,
    careLevelCode: nurseLevel,
    insuranceType: col(row, 'insurance_type'),
    riskTags: col(row, 'risk_tags'),
    skinTest: '',
    deptCode: col(row, 'dept_code'),
    deptName: col(row, 'dept_name'),
  }
}
