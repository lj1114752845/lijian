import { describe, expect, it } from 'vitest'

import { builtins } from '../src/builtins'
import { formatDateTime } from '../src/builtins'

describe('builtins 数值口径（与 Data.json 0140 脚本一致）', () => {
  it('$calcBMI：round(w/(h/100)², 1)', () => {
    expect(builtins.calcBMI(170, 65)).toBe(22.5)
    expect(builtins.calcBMI(160, 51.2)).toBe(20)
    expect(builtins.calcBMI(0, 65)).toBeNull()
    expect(builtins.calcBMI('170', '65')).toBe(22.5)
  })

  it('$bmiCategory 四档', () => {
    expect(builtins.bmiCategory(18)).toBe('偏瘦')
    expect(builtins.bmiCategory(18.5)).toBe('正常')
    expect(builtins.bmiCategory(23.9)).toBe('正常')
    expect(builtins.bmiCategory(24)).toBe('超重')
    expect(builtins.bmiCategory(27.9)).toBe('超重')
    expect(builtins.bmiCategory(28)).toBe('肥胖')
  })

  it('$riskLevel 四档', () => {
    expect(builtins.riskLevel(9)).toBe('极高危')
    expect(builtins.riskLevel(10)).toBe('高危')
    expect(builtins.riskLevel(12)).toBe('高危')
    expect(builtins.riskLevel(13)).toBe('中危')
    expect(builtins.riskLevel(18)).toBe('中危')
    expect(builtins.riskLevel(19)).toBe('低危')
  })

  it('数学/逻辑/字符串族', () => {
    expect(builtins.sum(1, '2', null, 3)).toBe(6)
    expect(builtins.sum([1, 2, null, 3])).toBe(6)
    expect(builtins.avg(2, 4, 'x')).toBe(3)
    expect(builtins.max(1, '9', null)).toBe(9)
    expect(builtins.max([])).toBeNull()
    expect(builtins.min('3', 1)).toBe(1)
    expect(builtins.join(['a', '', 'b'], '-')).toBe('a-b')
    expect(builtins.join(['发热', '咳嗽'])).toBe('发热、咳嗽')
    expect(builtins.round(1.234, 2)).toBe(1.23)
    expect(builtins.round(2.5, 0)).toBe(3)
    expect(builtins.iif(true, 'a', 'b')).toBe('a')
    expect(builtins.iif('', 'a', 'b')).toBe('b')
    expect(builtins.coalesce(null, '', 0, 'x')).toBe(0)
    expect(builtins.coalesce(null, '', 'x')).toBe('x')
    expect(builtins.concat('a', null, 1)).toBe('a1')
    expect(builtins.concat(['a', 'b'], 'c')).toBe('abc')
    expect(builtins.contains('头痛发热', '发热')).toBe(true)
    expect(builtins.substr('abcdef', 1, 3)).toBe('bcd')
  })

  it('$formatDate / $addDays / $now', () => {
    expect(builtins.formatDate(new Date(2026, 8, 10, 9, 5, 3), 'YYYY-MM-DD HH:mm:ss')).toBe(
      '2026-09-10 09:05:03',
    )
    expect(builtins.formatDate('2026-09-10T10:00:00', 'YYYY/MM/DD')).toBe('2026/09/10')
    expect(builtins.addDays('2026-09-10', 7)).toBe('2026-09-17')
    expect(builtins.addDays('2026-09-10T10:00:00', -1)).toBe('2026-09-09T10:00:00')
    const iso = builtins.now() as string
    expect(iso).toMatch(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}$/)
  })
})

describe('formatDateTime', () => {
  it('本地时区补零', () => {
    expect(formatDateTime(new Date(2026, 0, 5, 8, 7, 6))).toBe('2026-01-05 08:07:06')
    expect(formatDateTime(new Date(2026, 0, 5, 8, 7, 6), false)).toBe('2026-01-05')
  })
})
