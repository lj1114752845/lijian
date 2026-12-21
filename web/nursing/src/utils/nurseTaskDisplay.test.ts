import { describe, expect, it } from 'vitest'
import { nurseTaskContentNote, nurseTaskDisplayTitle, nurseTaskSurgeryNote } from './nurseTaskDisplay'

describe('nurseTaskDisplayTitle', () => {
  it('主行显示任务标题（各步骤不再被相同 content 淹没成同名）', () => {
    expect(
      nurseTaskDisplayTitle({
        title: '术前禁食核对 · 阑尾切除术',
        content: '禁食禁饮、备皮、术前评估',
      }),
    ).toBe('术前禁食核对 · 阑尾切除术')
  })

  it('标题为空时回退 content', () => {
    expect(nurseTaskDisplayTitle({ title: '  ', content: '术前准备' })).toBe('术前准备')
  })

  it('两者皆空显示占位符', () => {
    expect(nurseTaskDisplayTitle({ title: null, content: null })).toBe('—')
  })
})

describe('nurseTaskContentNote', () => {
  it('content 与标题不同时作补充说明', () => {
    expect(
      nurseTaskContentNote({ title: '术前禁食核对 · 阑尾切除术', content: '禁食禁饮、备皮、术前评估' }),
    ).toBe('禁食禁饮、备皮、术前评估')
  })

  it('content 与标题相同不重复展示', () => {
    expect(nurseTaskContentNote({ title: '巡视', content: '巡视' })).toBeNull()
  })

  it('打回原因不在补充说明展示', () => {
    expect(nurseTaskContentNote({ title: '巡视', content: '打回：证据不足' })).toBeNull()
  })

  it('空 content 返回 null', () => {
    expect(nurseTaskContentNote({ title: '巡视', content: '  ' })).toBeNull()
  })
})

describe('nurseTaskSurgeryNote', () => {
  it('payload 带手术名时展示「手术：名称」让护士看出是哪台手术', () => {
    expect(
      nurseTaskSurgeryNote({ payload: { surgeryName: '阑尾切除术', surgeryId: 'SU1' } }),
    ).toBe('手术：阑尾切除术')
  })

  it('无手术名返回 null（非手术派生任务不显示）', () => {
    expect(nurseTaskSurgeryNote({ payload: { itemName: '血钾' } })).toBeNull()
    expect(nurseTaskSurgeryNote({ payload: null })).toBeNull()
    expect(nurseTaskSurgeryNote({})).toBeNull()
  })

  it('手术名空白不展示', () => {
    expect(nurseTaskSurgeryNote({ payload: { surgeryName: '  ' } })).toBeNull()
  })
})
