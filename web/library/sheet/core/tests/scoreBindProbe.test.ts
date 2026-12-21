import { describe, expect, it } from 'vitest'
import { getSqlDb, setSqlRuntimeState } from '../src/script/sql/sqlEngine'
import { rewriteTemplateSql } from '../src/script/sql/rewrite'

describe('Score 绑定类型探针', () => {
  it('Score 为数值绑定，直接算术无需 CAST；Value 文本才需 CAST', async () => {
    const db = await getSqlDb()
    setSqlRuntimeState({
      getItemField: (code, attr) => (attr === 'score' ? 1 : '1 有时有'),
      getParam: () => null,
      getCross: () => null,
      getSheetScore: () => 0,
      getData: () => null,
    })
    const q = (sql: string) => db.exec(rewriteTemplateSql(sql))[0]?.values[0]?.[0]
    // Score 数值：40-2*1*5=30，无需 CAST
    expect(q('SELECT 40 - 2*@Item.N13.Score - 2*@Item.N14.Score - 2*@Item.N21.Score - 2*@Item.N24.Score - 2*@Item.N25.Score')).toBe(30)
    // 括号分组正常
    expect(q('SELECT (20 - @Item.N13.Score - @Item.N14.Score) * 2')).toBe(36)
    // Value 文本不 CAST 会被截断成前导数字
    expect(q('SELECT @Item.N13.Value + 1')).toBe(2) // '1 有时有'+1 → 1+1
    expect(q('SELECT CAST(@Item.N13.Value AS REAL) + 1')).toBe(2)
  })

  it('Score 可能为 NULL（字段不存在/未填）：NULL 传播整式，须 COALESCE 兜底', async () => {
    const db = await getSqlDb()
    // 模拟：N13 已填 score=1；N99 不存在 → getItemField 返回 null（script/index.ts:224）
    setSqlRuntimeState({
      getItemField: (code, attr) => {
        if (code === 'N99') return null
        return attr === 'score' ? 1 : '1 有时有'
      },
      getParam: () => null,
      getCross: () => null,
      getSheetScore: () => 0,
      getData: () => null,
    })
    const q = (sql: string) => db.exec(rewriteTemplateSql(sql))[0]?.values[0]?.[0]
    // 不防护：一个 NULL 把整式拖成 NULL
    expect(q('SELECT 40 - @Item.N13.Score - @Item.N99.Score')).toBeNull()
    // COALESCE 兜底：NULL 按 0 计
    expect(q('SELECT 40 - COALESCE(@Item.N13.Score,0) - COALESCE(@Item.N99.Score,0)')).toBe(39)
  })
})
