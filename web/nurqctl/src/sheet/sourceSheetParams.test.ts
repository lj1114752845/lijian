import { describe, expect, it } from 'vitest'
import { fillPlaceholders } from '@sheet/core'
import { buildSourceSheetParams } from './sourceSheetParams'

const event = {
  cureNo: 'ZY20261012001',
  patientName: '张敏',
  bedNo: '01',
  patientSex: '男',
  patientAge: '29岁',
  wardName: '呼吸一病区',
  deptName: '呼吸内科',
}

describe('源文书页眉病人参数（修复：质控打开源文书占位符未展开）', () => {
  it('事件病人字段映射为页眉占位符键', () => {
    const p = buildSourceSheetParams(event, '事件发生报告：跌倒', { code: 'Admin', name: '系统管理员' })
    expect(p.PatientName).toBe('张敏')
    expect(p.Gender).toBe('男')
    expect(p.AgeText).toBe('29岁')
    expect(p.BedNo).toBe('01')
    expect(p.WardName).toBe('呼吸一病区')
    expect(p.CureNo).toBe('ZY20261012001')
    expect(p.SheetName).toBe('事件发生报告：跌倒')
    expect(p.userName).toBe('系统管理员')
  })

  it('页眉占位符经 fillPlaceholders 展开为真实病人信息', () => {
    const doc = {
      header: [
        { value: '{{SheetName}}' },
        { value: '姓名 {{PatientName}}' },
        { value: '床号 {{BedNo}}' },
        { value: '诊疗号 {{CureNo}}' },
      ],
      main: [],
    }
    const out = fillPlaceholders(doc, buildSourceSheetParams(event, '跌倒报告', null)) as {
      header: Array<{ value: string }>
    }
    const joined = out.header.map((h) => h.value).join('|')
    expect(joined).toContain('张敏')
    expect(joined).toContain('跌倒报告')
    expect(joined).not.toContain('{{PatientName}}')
    expect(joined).not.toContain('{{SheetName}}')
  })

  it('事件为空不炸：占位符留空串而非原文', () => {
    const p = buildSourceSheetParams(null, '源文书', null)
    expect(p.PatientName).toBe('')
    const out = fillPlaceholders({ header: [{ value: '姓名 {{PatientName}}' }], main: [] }, p) as {
      header: Array<{ value: string }>
    }
    expect(out.header[0].value).toBe('姓名 ')
  })
})