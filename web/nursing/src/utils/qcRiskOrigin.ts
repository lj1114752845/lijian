import type { NurseTaskItem } from '../api/nurseTasks'

/** 高危加码推到护理任务：认 RISK_MEASURE，或 CARE_RULE 巡视 payload.qcOrigin===true。 */
export function isQcRiskOriginTask(row: NurseTaskItem): boolean {
  const src = (row.sourceType ?? '').trim().toUpperCase()
  if (src === 'RISK_MEASURE') return true
  const payload = row.payload
  if (!payload || typeof payload !== 'object') return false
  return payload.qcOrigin === true
}

/** 列表角标：质控·跌倒 / 质控加码 */
export function qcRiskOriginBadge(row: NurseTaskItem): string | null {
  if (!isQcRiskOriginTask(row)) return null
  const name = String(row.payload?.riskName ?? '').trim()
  if (name) return `质控·${name}`
  const code = String(row.payload?.riskCode ?? '').trim()
  if (code) return `质控·${code}`
  const title = (row.title || '').trim()
  const sep = title.indexOf('·')
  if (title.startsWith('高危') && sep >= 0) {
    const tail = title.slice(sep + 1).trim()
    if (tail) return `质控·${tail}`
  }
  return '质控加码'
}
