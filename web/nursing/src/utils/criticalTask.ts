import type { CriticalValue } from '../api/criticalValues'
import { formatDateTime, formatPatientLabel } from './format'

function criticalKindLabel(kind: string | null | undefined): string {
  const k = (kind ?? '').trim().toUpperCase()
  if (k === 'EXAM') return '检查危急值'
  if (k === 'LAB') return '检验危急值'
  return k || '危急值'
}

/** 弹窗标题：项目 + 结果（缺失时回落「危急值」）。 */
export function criticalValueTitle(
  row: Pick<CriticalValue, 'itemName' | 'resultValue' | 'resultUnit'>,
): string {
  const result = [row.resultValue, row.resultUnit].filter(Boolean).join(' ')
  const text = [row.itemName, result].filter(Boolean).join(' ').trim()
  return text || '危急值'
}

/** 危急值签收确认：只展示护士核对用字段（床号姓名 / 项目 / 结果）。 */
export function criticalValueDetailLines(row: CriticalValue): { label: string; value: string }[] {
  const pick = (v: string | null | undefined) => String(v ?? '').trim()

  const patient = formatPatientLabel(row.bedNo, row.patientName)
  const kindLabel = criticalKindLabel(row.kind)
  const item = pick(row.itemName)
  const resultText = [pick(row.resultValue), pick(row.resultUnit)].filter(Boolean).join(' ')
  const level = pick(row.criticalLevel)
  const remark = pick(row.notifyRemark)
  const reportTime = formatDateTime(row.reportTime)

  const lines: { label: string; value: string }[] = []
  if (patient) lines.push({ label: '患者', value: patient })
  lines.push({ label: '类型', value: kindLabel })
  if (item) lines.push({ label: '项目', value: item })
  if (resultText) lines.push({ label: '结果', value: resultText })
  if (level) lines.push({ label: '危急级别', value: level })
  if (reportTime !== '—') lines.push({ label: '报告时间', value: reportTime })
  if (remark) lines.push({ label: '说明', value: remark })
  return lines
}
