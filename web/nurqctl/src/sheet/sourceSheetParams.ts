import type { AdverseEvent } from '../api/adverse'

/**
 * 源文书页眉 $Param：事件台账已带病人快照（上报时冻结），直接映射为页眉占位符键，
 * 与护理端 externalParams 同口径（PascalCase）。质控只读预览不另查病人接口。
 */
export function buildSourceSheetParams(
  event: Pick<
    AdverseEvent,
    'cureNo' | 'patientName' | 'bedNo' | 'patientSex' | 'patientAge' | 'wardName' | 'deptName'
  > | null,
  sheetName: string,
  operator?: { code?: string | null; name?: string | null } | null,
): Record<string, unknown> {
  return {
    SheetName: sheetName,
    CureNo: event?.cureNo ?? '',
    PatientName: event?.patientName ?? '',
    BedNo: event?.bedNo ?? '',
    Gender: event?.patientSex ?? '',
    AgeText: event?.patientAge ?? '',
    WardName: event?.wardName ?? '',
    DeptName: event?.deptName ?? '',
    userId: operator?.code ?? '',
    userName: operator?.name ?? '',
  }
}