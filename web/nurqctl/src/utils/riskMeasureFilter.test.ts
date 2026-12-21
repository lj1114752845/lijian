import { describe, expect, it } from 'vitest'
import {
  clinicalMeasureMatches,
  ledgerMeasureMatches,
  riskMeasureFilterLabel,
} from './riskMeasureFilter'

describe('高危措施筛选', () => {
  it('加码措施默认显示未执行和已执行，取消需选全部或已取消', () => {
    expect(ledgerMeasureMatches({ status: -1 }, 'default')).toBe(true)
    expect(ledgerMeasureMatches({ status: 1 }, 'default')).toBe(true)
    expect(ledgerMeasureMatches({ status: 2 }, 'default')).toBe(false)
    expect(ledgerMeasureMatches({ status: 2 }, 'cancelled')).toBe(true)
    expect(ledgerMeasureMatches({ status: 2 }, 'all')).toBe(true)
  })

  it('临床措施默认只显示生效项，停止项即使执行过也需切已执行或已取消', () => {
    expect(clinicalMeasureMatches({ status: 1, executed: false }, 'default')).toBe(true)
    expect(clinicalMeasureMatches({ status: 1, executed: true }, 'default')).toBe(true)
    expect(clinicalMeasureMatches({ status: 2, executed: true }, 'default')).toBe(false)
    expect(clinicalMeasureMatches({ status: 2, executed: true }, 'done')).toBe(true)
    expect(clinicalMeasureMatches({ status: 2, executed: false }, 'cancelled')).toBe(true)
  })

  it('筛选文案与选项一致', () => {
    expect(riskMeasureFilterLabel('default')).toBe('未执行 + 已执行')
    expect(riskMeasureFilterLabel('all')).toBe('全部（含已取消）')
  })
})
