export type Gender = 'female' | 'male'
export type StayStatus = 'in' | 'out'
export type ArchiveStatus = 'open' | 'archived'

/** 管辖医护（工号 + 姓名） */
export interface BedStaff {
  empNo: string
  name: string
}

export interface BedPatient {
  id: string
  /** HIS 患者主索引 */
  patientId: string
  bedNo: string
  name: string
  age: string
  gender: Gender
  /** 诊疗号，对齐 lmn_visit.cure_no */
  cureNo: string
  diagnosis: string
  admitDate: string
  doctors: BedStaff[]
  nurses: BedStaff[]
  wardId: string
  stayStatus: StayStatus
  archiveStatus: ArchiveStatus
  /** 护理等级展示名（特/Ⅰ/Ⅱ/Ⅲ） */
  careLevel: string
  /** 护理等级代码（NURSE_LEVEL） */
  careLevelCode: string
  insuranceType?: string
  skinTest?: string
  riskTags?: string
  deptCode?: string
  deptName?: string
  admitSource?: string
  dangerLevel?: string
}

export interface WardTab {
  id: string
  code: string
  name: string
  extra?: string
  /** 页签病人数量 */
  count?: number
  parentId?: number | null
  parentName?: string | null
}

export function nurseTagType(tone: 'green' | 'blue'): 'success' | 'info' {
  return tone === 'blue' ? 'info' : 'success'
}
