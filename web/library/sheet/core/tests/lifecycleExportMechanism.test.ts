import { describe, expect, it } from 'vitest'

import { SheetEngine } from '../src/engine/sheetEngine'
import type { SheetConfigData } from '../src/types/config'

/**
 * 机制台账·生命周期 + import/export 组。
 * 覆盖：操作者戳（create/update）、submit 签名与时间、changedOnly 增量语义
 * （新建未 clearChanged 全量 / 有 id 增量 / 无 id 克隆全量）。
 * 状态机守卫（2→1/重复归档）已由 archivedGuard.test.ts 覆盖，不重复。
 */

const cfg: SheetConfigData = {
  code: 'LIFE_MECH',
  name: '生命周期机制',
  items: [
    { code: 'A', caption: '字段A', controlType: 'Text', sortOrder: 1 },
    { code: 'B', caption: '字段B', controlType: 'Text', sortOrder: 2 },
  ],
}

async function fresh(): Promise<SheetEngine> {
  const e = new SheetEngine()
  e.loadConfig(cfg)
  await e.createData('LIFE_MECH')
  return e
}

describe('生命周期：操作者戳与签名', () => {
  it('createData 写 createBy/createName', async () => {
    const e = await fresh()
    e.setOperator('N001', '护士甲')
    // 重新新建以带上操作人
    const e2 = new SheetEngine()
    e2.loadConfig(cfg)
    e2.setOperator('N001', '护士甲')
    await e2.createData('LIFE_MECH')
    const rec = e2.exportJSON().record
    expect(rec.createBy).toBe('N001')
    expect(rec.createName).toBe('护士甲')
  })

  it('saveDraft/submit 写 updateBy/updateName', async () => {
    const e = await fresh()
    e.setOperator('N002', '护士乙')
    e.saveDraft()
    expect(e.exportJSON().record.updateBy).toBe('N002')
    e.submit()
    const rec = e.exportJSON().record
    expect(rec.updateBy).toBe('N002')
    expect(rec.updateName).toBe('护士乙')
  })

  it('submit 未传签名人回退操作人；传则用签名人', async () => {
    const e = await fresh()
    e.setOperator('N001', '护士甲')
    e.submit()
    expect(e.exportJSON().record.signerId).toBe('N001')

    const e2 = await fresh()
    e2.setOperator('N001', '护士甲')
    e2.submit('N999', '医生丙')
    const rec = e2.exportJSON().record
    expect(rec.signerId).toBe('N999')
    expect(rec.signerName).toBe('医生丙')
    expect(rec.submitTime).toBeTruthy()
  })
})

describe('import/export：changedOnly 语义', () => {
  it('新建未 clearChanged：changedOnly 不按标记过滤（非空字段全出）', async () => {
    const e = await fresh()
    await e.setFieldValue('A', 'a', 'a')
    await e.setFieldValue('B', 'b', 'b')
    const d = e.exportJSON({ changedOnly: true })
    expect(Object.keys(d.details).sort()).toEqual(['A', 'B'])
  })

  it('空字段不写入 details（shouldPersist 语义）', async () => {
    const e = await fresh()
    await e.setFieldValue('A', 'a', 'a')
    const d = e.exportJSON()
    expect(Object.keys(d.details)).toEqual(['A'])
  })

  it('有 id 回显 + clearChanged 后：changedOnly 仅含改过字段', async () => {
    const e = await fresh()
    await e.setFieldValue('A', 'a', 'a')
    e.saveDraft()
    const full = e.exportJSON()
    full.record.id = '123'

    const e2 = new SheetEngine()
    e2.loadConfig(cfg)
    await e2.importJSON(full)
    e2.clearChanged()
    await e2.setFieldValue('B', 'b', 'b')
    const inc = e2.exportJSON({ changedOnly: true })
    expect(Object.keys(inc.details)).toEqual(['B'])
  })

  it('无 id 克隆：changedOnly 不按标记过滤（非空字段全出）', async () => {
    const e = await fresh()
    await e.setFieldValue('A', 'a', 'a')
    await e.setFieldValue('B', 'b', 'b')
    const clone = e.exportJSON()
    clone.record.id = null

    const e2 = new SheetEngine()
    e2.loadConfig(cfg)
    await e2.importJSON(clone)
    const d = e2.exportJSON({ changedOnly: true })
    expect(Object.keys(d.details).sort()).toEqual(['A', 'B'])
  })
})
