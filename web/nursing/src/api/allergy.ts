import { request } from './http'

export interface AllergyItem {
  id: number
  patientId?: string | null
  medicalRecordNo: string
  cureNo: string
  allergenCode: string
  allergenName: string
  allergyType?: string | null
  reaction?: string | null
  severityName?: string | null
  recordedTime?: string | null
  source?: string | null
}

/** 过敏史只读（HIS 同步后展示；护理端不维护） */
export function listAllergies(cureNo: string): Promise<AllergyItem[]> {
  return request(`/allergies?cureNo=${encodeURIComponent(cureNo)}`)
}
