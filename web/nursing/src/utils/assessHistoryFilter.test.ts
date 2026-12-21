import { describe, expect, it } from 'vitest'
import type { SheetAssessmentSummary } from '../api/sheetAssessments'
import { filterAssessHistory } from './assessHistoryFilter'

function row(partial: Partial<SheetAssessmentSummary> & Pick<SheetAssessmentSummary, 'id'>): SheetAssessmentSummary {
  return {
    sheetCode: 'ASSESS_FALL',
    sheetName: '跌倒风险评估',
    patientId: 'P1',
    cureNo: 'ZY001',
    score: 0,
    status: 1,
    createName: '张三',
    updateName: null,
    ...partial,
  }
}

describe('filterAssessHistory', () => {
  const rows = [
    row({ id: '1', sheetCode: 'ASSESS_FALL', sheetName: '跌倒风险评估', createName: '张三' }),
    row({ id: '2', sheetCode: 'ASSESS_PAIN', sheetName: '疼痛评估记录单', createName: '李四', status: 2 }),
    row({ id: '3', sheetCode: 'NQI_ADMISSION', sheetName: null, createName: '王五', updateName: '赵六' }),
  ]

  it('空关键字返回全部', () => {
    expect(filterAssessHistory(rows, '')).toEqual(rows)
    expect(filterAssessHistory(rows, '   ')).toEqual(rows)
  })

  it('按文书名称匹配（忽略大小写与首尾空白）', () => {
    expect(filterAssessHistory(rows, ' 疼痛 ').map((r) => r.id)).toEqual(['2'])
  })

  it('按文书编码匹配（忽略大小写）', () => {
    expect(filterAssessHistory(rows, 'nqi_admission').map((r) => r.id)).toEqual(['3'])
  })

  it('名称为空时回退编码仍可命中', () => {
    expect(filterAssessHistory(rows, 'NQI').map((r) => r.id)).toEqual(['3'])
  })

  it('按创建人/更新人匹配', () => {
    expect(filterAssessHistory(rows, '李四').map((r) => r.id)).toEqual(['2'])
    expect(filterAssessHistory(rows, '赵六').map((r) => r.id)).toEqual(['3'])
  })

  it('无命中返回空数组', () => {
    expect(filterAssessHistory(rows, '不存在')).toEqual([])
  })
})
