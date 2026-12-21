export type RiskMeasureFilter = 'default' | 'all' | 'pending' | 'done' | 'cancelled'

export const RISK_MEASURE_FILTER_OPTIONS: Array<{ label: string; value: RiskMeasureFilter }> = [
  { label: '未执行 + 已执行', value: 'default' },
  { label: '全部（含已取消）', value: 'all' },
  { label: '未执行', value: 'pending' },
  { label: '已执行', value: 'done' },
  { label: '已取消', value: 'cancelled' },
]

export function riskMeasureFilterLabel(value: RiskMeasureFilter): string {
  return RISK_MEASURE_FILTER_OPTIONS.find((item) => item.value === value)?.label ?? '未执行 + 已执行'
}

/** 加码措施结论码：-1 未执行 / 1 已执行 / 2 已取消。 */
export function ledgerMeasureMatches(
  measure: { status: number },
  filter: RiskMeasureFilter,
): boolean {
  if (filter === 'all') return true
  if (filter === 'pending') return measure.status === -1
  if (filter === 'done') return measure.status === 1
  if (filter === 'cancelled') return measure.status === 2
  return measure.status === -1 || measure.status === 1
}

/** 临床措施 status 1=生效 / 2=停止，执行与否另看 executed。 */
export function clinicalMeasureMatches(
  measure: { status: number; executed: boolean },
  filter: RiskMeasureFilter,
): boolean {
  if (filter === 'all') return true
  if (filter === 'pending') return measure.status === 1 && !measure.executed
  if (filter === 'done') return measure.executed
  if (filter === 'cancelled') return measure.status === 2
  return measure.status === 1
}
