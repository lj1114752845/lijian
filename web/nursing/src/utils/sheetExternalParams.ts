/** 文书 $Param：病人字段 + 任务 payload 扩展键（HisOrderId 等） */

export type SheetParamPatient = {
  cureNo?: string | null
  patientId?: string | null
  id?: string | null
  name?: string | null
  bedNo?: string | null
  gender?: string | null
  age?: string | null
  diagnosis?: string | null
  admitDate?: string | null
  careLevel?: string | null
  careLevelCode?: string | null
  deptCode?: string | null
  deptName?: string | null
  wardId?: string | null
}

export function genderLabel(g: string | undefined | null): string {
  if (g === 'male' || g === '男') return '男'
  if (g === 'female' || g === '女') return '女'
  return (g ?? '').trim()
}

export function parseAgeYears(age: string | undefined | null): number | '' {
  if (!age) return ''
  const m = String(age).match(/(\d+)/)
  return m ? Number(m[1]) : ''
}

export function buildPatientExternalParams(
  p: SheetParamPatient | null | undefined,
  operator: { code: string; name: string },
  wardName = '',
): Record<string, string | number> {
  return {
    CureNo: (p?.cureNo ?? '').trim(),
    PatientName: (p?.name ?? '').trim(),
    BedNo: (p?.bedNo ?? '').trim(),
    Gender: genderLabel(p?.gender),
    AgeText: p?.age ?? '',
    AgeYears: parseAgeYears(p?.age),
    Diagnosis: p?.diagnosis ?? '',
    AdmitDate: p?.admitDate ?? '',
    CareLevel: p?.careLevel ?? '',
    CareLevelCode: p?.careLevelCode ?? '',
    DeptCode: p?.deptCode ?? '',
    DeptName: p?.deptName ?? '',
    WardId: p?.wardId ?? '',
    WardName: wardName || p?.wardId || '',
    userId: operator.code,
    userName: operator.name,
  }
}

/**
 * 任务 payload（camelCase）→ $Param（PascalCase）。
 * 现行键：hisOrderId / execPlanId / itemName。
 */
export function mergeTaskPayloadParams(
  base: Record<string, string | number>,
  payload: Record<string, unknown> | null | undefined,
): Record<string, string | number | unknown> {
  const out: Record<string, string | number | unknown> = { ...base }
  if (!payload) return out
  const str = (k: string) => {
    const v = payload[k]
    return v != null && String(v).trim() !== '' ? String(v).trim() : ''
  }
  out.HisOrderId = str('hisOrderId')
  out.ExecPlanId = str('execPlanId')
  out.ItemName = str('itemName')
  return out
}

export function isSheetFillTask(row: {
  taskType?: string | null
  sourceType?: string | null
  sheetCode?: string | null
}): boolean {
  const type = (row.taskType ?? '').trim().toLowerCase()
  const source = (row.sourceType ?? '').trim().toUpperCase()
  // 皮试结果已抽离至独立皮试模块（PDA）；PC 文书抽屉不再挂 his_skin_result
  return (type === 'sheet' || source === 'SHEET') && !!(row.sheetCode ?? '').trim()
}
