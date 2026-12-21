/** 质控检查计划状态 → NTag type（单一源，避免各页漏 CLOSED/IMPROVING）。 */
export function checkPlanStatusType(
  status: string,
): 'default' | 'info' | 'success' | 'warning' | 'error' {
  switch (status) {
    case 'DONE':
    case 'CLOSED':
      return 'success'
    case 'IN_PROGRESS':
      return 'info'
    case 'IMPROVING':
    case 'PLANNED':
      return 'warning'
    case 'CANCELLED':
      return 'error'
    default:
      return 'default'
  }
}
