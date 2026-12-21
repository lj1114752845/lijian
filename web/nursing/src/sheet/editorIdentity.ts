/** 文书编辑器打开时冻结的病人身份；页面后续切人不得改写它。 */
export interface SheetEditorIdentity {
  readonly patientId: string
  readonly visitId: string
  readonly cureNo: string
  readonly externalParams: Readonly<Record<string, unknown>>
}

export function captureSheetEditorIdentity(input: {
  patientId: string
  visitId: string
  cureNo: string
  externalParams: Record<string, unknown>
}): SheetEditorIdentity {
  return Object.freeze({
    patientId: input.patientId.trim(),
    visitId: input.visitId.trim(),
    cureNo: input.cureNo.trim(),
    externalParams: Object.freeze({ ...input.externalParams }),
  })
}

export function isSameSheetEditorPatient(
  left: Pick<SheetEditorIdentity, 'patientId' | 'visitId' | 'cureNo'> | null | undefined,
  right: Pick<SheetEditorIdentity, 'patientId' | 'visitId' | 'cureNo'> | null | undefined,
): boolean {
  if (!left || !right) return false
  return (
    left.patientId === right.patientId &&
    left.visitId === right.visitId &&
    left.cureNo === right.cureNo
  )
}
