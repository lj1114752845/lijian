import { beforeAll, describe, expect, it } from 'vitest'

import { seedDemoDictData } from '../src/adapters/mock'
import type { SqlRuntimeState } from '../src/script/sql'
import { rewriteTemplateSql, runSqlOptions, runSqlTemplate } from '../src/script/sql'
import { tokenize } from '../src/script/sql/tokenizer'

beforeAll(async () => {
  await seedDemoDictData()
})

/** 测试用运行时状态：按字段码取值 */
function makeState(
  fields: Record<string, { value?: unknown; text?: unknown; additionalText?: unknown; score?: unknown }>,
  params: Record<string, unknown> = {},
): SqlRuntimeState {
  return {
    getItemField(code, attr) {
      const cell = fields[code]
      if (!cell) return null
      const v =
        attr === 'text'
          ? cell.text
          : attr === 'additionalText'
            ? cell.additionalText
            : attr === 'score'
              ? cell.score
              : cell.value
      return v === undefined || v === null ? null : String(v)
    },
    getParam(name) {
      const v = params[name]
      if (v === undefined || v === null) return null
      return typeof v === 'number' || typeof v === 'string' ? v : String(v)
    },
    getCross() {
      return null
    },
    getSheetScore() {
      return 0
    },
    getData() {
      return null
    },
  }
}

// 推荐：列名=属性名，与 JS return { visible, required, value } 同构
const UI_EXPR_0020 =
  "SELECT CASE WHEN @Item.0010.Value IN ('CVC', 'PICC') THEN 1 ELSE 0 END AS visible, CASE WHEN @Item.0010.Value IN ('CVC', 'PICC') THEN 1 ELSE 0 END AS required"
const VALUE_EXPR_0030 =
  "SELECT CASE WHEN @Item.0010.Value IN ('CVC', 'PICC') THEN '10' ELSE '' END AS value"
const PRELOAD_0031 = 'SELECT $now() AS value'
const OPTION_SQL_0011 =
  'SELECT code AS value, name AS text FROM dict_catheter WHERE enabled = 1 AND dept_code = $Param.deptCode ORDER BY sort_order'
const OPTION_SQL_0175 =
  'SELECT dept_code AS value, dept_name AS text, parent_code AS parent FROM dict_department WHERE enabled = 1 ORDER BY sort_order'

describe('方言改写', () => {
  it('@Item / @Sheet / $Param / $builtin 改写为标准 SQL', () => {
    expect(rewriteTemplateSql('@Item.0010.Value IN (@VTALS.体温)')).toBe(
      "ITEM_FIELD('0010', 'value') IN (CROSS_FIELD('VTALS', '体温'))",
    )
    expect(rewriteTemplateSql('$Param.deptCode = $now()')).toBe("PARAM('deptCode') = F_NOW()")
    expect(rewriteTemplateSql('@Item.0020.Text')).toBe("ITEM_FIELD('0020', 'text')")
  })

  it('字符串与双单引号转义保留', () => {
    expect(rewriteTemplateSql("'it''s'")).toBe("'it''s'")
  })

  it('tokenizer 保持 ref/param 整体读入', () => {
    const tokens = tokenize('@Item.0010.Value IN ($Param.deptCode, $now)')
    const types = tokens.map((t) => t.type)
    expect(types).toEqual(['ref', 'word', 'op', 'param', 'op', 'param', 'op', 'eof'])
    expect(tokens[0].value).toBe('Item.0010.Value')
  })
})

describe('模板执行（列名=属性名，经 sql.js）', () => {
  it('0020 UIExpr：CVC 时显隐+必填', async () => {
    const changes = await runSqlTemplate(
      UI_EXPR_0020,
      makeState({ '0010': { value: 'CVC', text: '中心静脉导管' } }),
    )
    expect(changes).toEqual([
      { key: 'visible', value: 1 },
      { key: 'required', value: 1 },
    ])
  })

  it('0020 UIExpr：DC 时隐藏+非必填', async () => {
    const changes = await runSqlTemplate(
      UI_EXPR_0020,
      makeState({ '0010': { value: 'DC', text: '深静脉导管' } }),
    )
    expect(changes).toEqual([
      { key: 'visible', value: 0 },
      { key: 'required', value: 0 },
    ])
  })

  it('0030 dataExpr：CVC 时预填 10，否则清空', async () => {
    const cvc = await runSqlTemplate(
      VALUE_EXPR_0030,
      makeState({ '0010': { value: 'CVC', text: '' } }),
    )
    expect(cvc).toEqual([{ key: 'value', value: '10' }])
    const dc = await runSqlTemplate(
      VALUE_EXPR_0030,
      makeState({ '0010': { value: 'DC', text: '' } }),
    )
    expect(dc).toEqual([{ key: 'value', value: '' }])
  })

  it('0031 preload：$now() 返回 ISO 形态', async () => {
    const changes = await runSqlTemplate(PRELOAD_0031, makeState({}))
    expect(changes).toHaveLength(1)
    expect(changes[0].key).toBe('value')
    expect(String(changes[0].value)).toMatch(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}$/)
  })

  it('@Param 参数注入', async () => {
    const sql = 'SELECT $Param.userName AS value'
    const changes = await runSqlTemplate(sql, makeState({}, { userName: '李护士' }))
    expect(changes).toEqual([{ key: 'value', value: '李护士' }])
  })

  it('AgeYears CASE 推导年龄段（实施常用 SQL）', async () => {
    const sql = `
      SELECT CASE
        WHEN $Param.AgeYears IS NULL OR CAST($Param.AgeYears AS TEXT) = '' THEN ''
        WHEN CAST($Param.AgeYears AS REAL) < 65 THEN '0'
        WHEN CAST($Param.AgeYears AS REAL) < 80 THEN '1'
        ELSE '2'
      END AS value,
      CASE
        WHEN $Param.AgeYears IS NULL OR CAST($Param.AgeYears AS TEXT) = '' THEN ''
        WHEN CAST($Param.AgeYears AS REAL) < 65 THEN '<65岁'
        WHEN CAST($Param.AgeYears AS REAL) < 80 THEN '65–79岁'
        ELSE '≥80岁'
      END AS text
    `
    expect(await runSqlTemplate(sql, makeState({}, { AgeYears: 70 }))).toEqual([
      { key: 'value', value: '1' },
      { key: 'text', value: '65–79岁' },
    ])
    expect(await runSqlTemplate(sql, makeState({}, { AgeYears: '' }))).toEqual([
      { key: 'value', value: '' },
      { key: 'text', value: '' },
    ])
  })

  it('一行多列：一次返回 value+text', async () => {
    const sql = "SELECT '7' AS value, '7' AS text"
    const changes = await runSqlTemplate(sql, makeState({}))
    expect(changes).toEqual([
      { key: 'value', value: '7' },
      { key: 'text', value: '7' },
    ])
  })

  it('CASE 内字符串含 UNION ALL 不误切（SQLite 原生处理）', async () => {
    const sql = "SELECT CASE WHEN 1 = 1 THEN 'UNION ALL' ELSE 'x' END AS value"
    const changes = await runSqlTemplate(sql, makeState({}))
    expect(changes).toEqual([{ key: 'value', value: 'UNION ALL' }])
  })

  it('字段缺失 → NULL → CASE 走 ELSE（SQL 三值逻辑）', async () => {
    const changes = await runSqlTemplate(VALUE_EXPR_0030, makeState({}))
    expect(changes).toEqual([{ key: 'value', value: '' }])
  })

  it('未知列名 → 跳过并告警', async () => {
    const warnings: unknown[][] = []
    const { setLogger, resetLogger } = await import('../src/utils/logger')
    setLogger({ warn: (...args) => warnings.push(args) })
    try {
      const sql = 'SELECT 1 AS foo'
      const changes = await runSqlTemplate(sql, makeState({}))
      expect(changes).toEqual([])
      expect(warnings.some((w) => String(w[0]).includes('unknown result column'))).toBe(true)
    } finally {
      resetLogger()
    }
  })

  it('非法 SQL 整条降级跳过，不抛异常', async () => {
    const sql = 'SELECT oops AS value FROM'
    const changes = await runSqlTemplate(sql, makeState({}))
    expect(changes).toEqual([])
  })
})

describe('行查询（选项 SQL，内部 sql.js 实例）', () => {
  it('@Item 过滤选项（传入 SqlRuntimeState）', async () => {
    const sql = `
SELECT value, text FROM (
  SELECT 'WATER' AS value, '饮水' AS text WHERE @Item.DIRECTION.Value = 'IN'
  UNION ALL
  SELECT 'URINE' AS value, '尿量' AS text WHERE @Item.DIRECTION.Value = 'OUT'
)`
    const inOpts = await runSqlOptions(sql, makeState({ DIRECTION: { value: 'IN' } }))
    expect(inOpts.map((o) => o.value)).toEqual(['WATER'])
    const outOpts = await runSqlOptions(sql, makeState({ DIRECTION: { value: 'OUT' } }))
    expect(outOpts.map((o) => o.value)).toEqual(['URINE'])
  })

  it('dict_catheter 查询返回选项行（顺序由 SQL ORDER BY 保证）', async () => {
    const options = await runSqlOptions(OPTION_SQL_0011, makeState({}, { deptCode: 'ICU' }))
    // 选项 SQL 只 SELECT 了 value/text 两列，行内无 sort_order（引擎按数组顺序保留）
    expect(options.map((o) => o.toJSON())).toEqual([
      { value: 'CVC', text: '中心静脉导管', sortOrder: 0, weightedScore: 0, isDefault: 0, allowAdditional: 0 },
      { value: 'PICC', text: '经外周中心静脉导管', sortOrder: 0, weightedScore: 0, isDefault: 0, allowAdditional: 0 },
      { value: 'DC', text: '深静脉导管', sortOrder: 0, weightedScore: 0, isDefault: 0, allowAdditional: 0 },
    ])
  })

  it('dict_department 选项映射 value/text', async () => {
    const options = await runSqlOptions(OPTION_SQL_0175)
    expect(options[0]).toMatchObject({ value: 'ICU', text: '重症医学科' })
    expect(options[1]).toMatchObject({ value: 'ICU1', text: '重症一区' })
    expect(options).toHaveLength(6)
  })

  it('未知表 → 抛错（由 ScriptRunner 收成失败并保留旧选项）', async () => {
    await expect(runSqlOptions('SELECT code AS value FROM unknown_table')).rejects.toThrow()
  })
})
