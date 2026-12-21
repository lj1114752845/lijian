import { describe, expect, it } from 'vitest'

import { rewriteTemplateSql, runSqlTemplate } from '../src/script/sql'
import type { SqlRuntimeState } from '../src/script/sql'

function makeState(
  fields: Record<string, { value?: string | null; text?: string | null; score?: number | null }> = {},
  params: Record<string, unknown> = {},
  score = 0,
): SqlRuntimeState {
  return {
    getItemField: (code, attr) => {
      const f = fields[code]
      if (!f) return null
      if (attr === 'text') return f.text ?? null
      if (attr === 'score') return f.score ?? null
      return f.value ?? null
    },
    getParam: (name) => {
      const v = params[name]
      if (v === undefined || v === null) return null
      return typeof v === 'number' || typeof v === 'string' ? v : String(v)
    },
    getCross: () => null,
    getSheetScore: () => score,
    getData: () => null,
  }
}

describe('sql tokenizer dotted id / block comment', () => {
  it('keeps table.column as one word', () => {
    expect(rewriteTemplateSql(`SELECT dict_catheter.code AS value`)).toBe(
      `SELECT dict_catheter.code AS value`,
    )
  })

  it('strips block comments', () => {
    expect(rewriteTemplateSql(`SELECT /* note */ 1 AS value`)).toBe(`SELECT 1 AS value`)
  })
})

describe('sql rewrite CAST / ||', () => {
  it('preserves || concat operator', () => {
    expect(rewriteTemplateSql(`SELECT '当前总分：' || CAST($Score AS TEXT) AS value`)).toBe(
      `SELECT '当前总分：' || CAST (SHEET_SCORE() AS TEXT) AS value`,
    )
  })

  it('runs assessDate $formatDate($now())', async () => {
    const sql = `SELECT $formatDate($now(), 'YYYY-MM-DD HH:mm:ss') AS value`
    expect(rewriteTemplateSql(sql)).toBe(
      `SELECT F_FORMAT_DATE(F_NOW(), 'YYYY-MM-DD HH:mm:ss') AS value`,
    )
    const changes = await runSqlTemplate(sql, makeState())
    expect(String(changes.find((c) => c.key === 'value')?.value ?? '')).toMatch(
      /^\d{4}-\d{2}-\d{2} /,
    )
  })

  it('runs ageBand CAST INTEGER', async () => {
    const sql = `
SELECT
  CASE
    WHEN CAST($Param.AgeYears AS INTEGER) >= 75 THEN 'gte75'
    ELSE 'lt65'
  END AS value`
    const changes = await runSqlTemplate(sql, makeState({}, { AgeYears: 78 }))
    expect(changes).toEqual([{ key: 'value', value: 'gte75' }])
  })

  it('runs totalHint concat with score', async () => {
    const sql = `SELECT '当前总分：' || CAST($Score AS TEXT) AS value`
    const changes = await runSqlTemplate(sql, makeState({}, {}, 4))
    expect(changes[0]?.key).toBe('value')
    expect(String(changes[0]?.value)).toMatch(/^当前总分：4/)
  })
})
