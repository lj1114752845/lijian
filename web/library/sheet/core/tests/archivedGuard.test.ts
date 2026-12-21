import { describe, expect, it } from 'vitest'

import { SheetEngine } from '../src/engine/sheetEngine'
import type { SheetConfigData } from '../src/types/config'

const cfg: SheetConfigData = {
  code: 'ARCHIVE_DEMO',
  name: '归档守卫',
  items: [{ code: 'A', caption: '字段A', controlType: 'Text', sortOrder: 1 }],
}

/**
 * 10-H4：归档（status=2）后只读为既定语义。
 * saveDraft/submit 入口须拒绝归档记录，禁止 2→1 降级或重复归档篡改签名。
 */
describe('归档后状态机守卫（10-H4）', () => {
  it('归档后 saveDraft 不得把 status 降回草稿', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(cfg)
    await engine.createData('ARCHIVE_DEMO')
    engine.submit('N001', '护士甲')
    expect(engine.getFormData().record.status).toBe(2)

    engine.saveDraft()
    expect(engine.getFormData().record.status).toBe(2)
  })

  it('归档后 submit 不得篡改签名/提交时间', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(cfg)
    await engine.createData('ARCHIVE_DEMO')
    engine.submit('N001', '护士甲')
    const before = engine.getFormData().record

    engine.submit('N999', '护士乙')
    const after = engine.getFormData().record
    expect(after.status).toBe(2)
    expect(after.signerId).toBe(before.signerId)
    expect(after.signerName).toBe(before.signerName)
    expect(after.submitTime).toBe(before.submitTime)
  })

  it('未归档时 saveDraft/submit 正常流转', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(cfg)
    await engine.createData('ARCHIVE_DEMO')

    engine.saveDraft()
    expect(engine.getFormData().record.status).toBe(1)
    engine.submit('N001', '护士甲')
    expect(engine.getFormData().record.status).toBe(2)
  })
})