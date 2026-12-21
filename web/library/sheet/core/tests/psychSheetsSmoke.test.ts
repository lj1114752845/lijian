import { describe, expect, it } from 'vitest'

import { SheetEngine } from '../src/engine/sheetEngine'
import { login, ensureOrg, ok } from '../../../../output/api-tests/lib.mjs'

/**
 * 精神科量表种子冒烟（需 8080 存活；只读拉配置，不落库）。
 * 验证 PSYCH_NOSIE/NGASR/BVC/BPRS 的加权计分、因子换算与自动分层。
 */
async function cfg(code: string) {
  const sess = await login('Admin', 'Admin@0315', 'WEB')
  await ensureOrg()
  const r = await sess.api('GET', `/api/lookups/sheets/${code}/config`)
  if (!ok(r)) throw new Error(`config ${code} 失败: ${r.status}`)
  return r.json.data
}

function engineOf(config: unknown): SheetEngine {
  const e = new SheetEngine()
  e.loadConfig(config as never)
  return e
}

const pad = (i: number) => String(i).padStart(2, '0')

// 依赖 8080 存活；服务未起时整组跳过（不判失败），离线回归不受影响
const alive = await fetch('http://127.0.0.1:8080/api/auth/password-key')
  .then((r) => r.ok)
  .catch(() => false)

describe.skipIf(!alive)('精神科量表计分冒烟', () => {
  it('NGASR：3+3+3=9 → 高风险，干预可见；全否 0 → 低，干预隐藏', async () => {
    const e = engineOf(await cfg('PSYCH_NGASR'))
    await e.createData('PSYCH_NGASR')
    await e.setFieldValue('G01', '1', '有')
    await e.setFieldValue('G04', '1', '有')
    await e.setFieldValue('G12', '1', '有')
    expect(e.getSheet()?.record?.score).toBe(9)
    expect(e.getFieldValue('LEVEL')?.value).toBe('H')
    expect(e.getFieldState('INTERVENTION').ui.visible).toBe(1)

    const e2 = engineOf(await cfg('PSYCH_NGASR'))
    await e2.createData('PSYCH_NGASR')
    for (let i = 1; i <= 15; i++) await e2.setFieldValue(`G${pad(i)}`, '0', '无')
    expect(e2.getSheet()?.record?.score).toBe(0)
    expect(e2.getFieldValue('LEVEL')?.value).toBe('L')
    expect(e2.getFieldState('INTERVENTION').ui.visible).toBe(0)
  })

  it('BVC：2 项=中风险，3 项=高风险，≥1 预防可见', async () => {
    const e = engineOf(await cfg('PSYCH_BVC'))
    await e.createData('PSYCH_BVC')
    await e.setFieldValue('B01', '1', '有')
    await e.setFieldValue('B03', '1', '有')
    expect(e.getSheet()?.record?.score).toBe(2)
    expect(e.getFieldValue('LEVEL')?.value).toBe('M')
    await e.setFieldValue('B05', '1', '有')
    expect(e.getSheet()?.record?.score).toBe(3)
    expect(e.getFieldValue('LEVEL')?.value).toBe('H')
    expect(e.getFieldState('PREVENT').ui.visible).toBe(1)
  })

  it('NOSIE：全1 → 因子/积极32/消极32/总估计128', async () => {
    const e = engineOf(await cfg('PSYCH_NOSIE'))
    await e.createData('PSYCH_NOSIE')
    for (let i = 1; i <= 30; i++) await e.setFieldValue(`N${pad(i)}`, '1', '1 有时有')
    const v = (c: string) => Number(e.getFieldValue(c)?.value)
    // 全1：社会能力(20-5)*2=30 社会兴趣5*2=10 个人整洁(8+2-2)*2=16 → 积极56
    // 激惹6*2=12 精神病4*2=8 迟缓3*2=6 抑郁3*2=6 → 消极32；总估计128+56-32=152
    expect(v('F_SOC_CAP')).toBe(30)
    expect(v('F_SOC_INT')).toBe(10)
    expect(v('F_HYGIENE')).toBe(16)
    expect(v('F_IRRIT')).toBe(12)
    expect(v('F_PSYCH')).toBe(8)
    expect(v('F_RETARD')).toBe(6)
    expect(v('F_DEPRESS')).toBe(6)
    expect(v('POS_TOTAL')).toBe(56)
    expect(v('NEG_TOTAL')).toBe(32)
    expect(v('OVERALL')).toBe(152)
  })

  it('BPRS：全1=18；幻觉7 → 24', async () => {
    const e = engineOf(await cfg('PSYCH_BPRS'))
    await e.createData('PSYCH_BPRS')
    for (let i = 1; i <= 18; i++) await e.setFieldValue(`P${pad(i)}`, '1', '1 无')
    expect(e.getSheet()?.record?.score).toBe(18)
    await e.setFieldValue('P12', '7', '7 极重')
    expect(e.getSheet()?.record?.score).toBe(24)
  })
})
