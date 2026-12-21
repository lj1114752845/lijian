import { describe, expect, it } from 'vitest'

import { ScriptRunner } from '../src/script'
import type { ScriptRunnerDeps } from '../src/script'
import { preprocessJs } from '../src/script/js/preprocess'
import { normalizeSelfChanges, runJsScript } from '../src/script/js/runner'
import { SheetItem } from '../src/entities/meta/SheetItem'
import type { CrossSheetData } from '../src/types/adapters'
import type { FieldValue } from '../src/types/record'

/** 构造测试用 ScriptRunner：字段快照 + 宿主注入能力（api/serverSql/confirm/crossSheetData） */
function makeRunner(
  fields: Record<string, FieldValue> = {},
  param: Record<string, unknown> = {},
  injected?: {
    api?: ScriptRunnerDeps['api']
    serverSql?: ScriptRunnerDeps['serverSql']
    confirm?: ScriptRunnerDeps['confirm']
    crossSheetData?: CrossSheetData
  },
): { runner: ScriptRunner; deps: ScriptRunnerDeps } {
  const deps: ScriptRunnerDeps = {
    getFieldValue: (code) => fields[code] ?? { value: null, text: null },
    getFieldsSnapshot: () => ({ ...fields }),
    param,
    getDataBag: () => ({}),
    getContext: () => ({
      sheetCode: 'T',
      recordId: 'R1',
      patientId: 'P1',
      visitId: 'V1',
      recordTime: '2026-09-10 08:00:00',
      status: 1,
      score: 0,
    }),
    crossSheetData: injected?.crossSheetData ?? {},
    confirm: injected?.confirm ?? (async () => true),
    api: injected?.api,
    serverSql: injected?.serverSql,
  }
  return { runner: new ScriptRunner(deps), deps }
}

describe('preprocess 改写快照', () => {
  it('{0040} 加引号；{c} 单字母裸写；多字符字段码也加引号', () => {
    expect(preprocessJs('{0040}.value', '0030').source).toBe('__f["0040"].value')
    expect(preprocessJs('fields.map(c => parseFloat({c}.value || 0))', '0030').source).toBe(
      'fields.map(c => parseFloat(__f[c].value || 0))',
    )
    expect(preprocessJs('{print_status}.value', '0030').source).toBe('__f["print_status"].value')
    expect(preprocessJs('{TAB_HIDE}.value', 'P_HIDE').source).toBe('__f["TAB_HIDE"].value')
  })

  it('{self} / @跨文书 / $Param / $builtin', () => {
    expect(preprocessJs('{self}.value', '0030').source).toBe('__f["0030"].value')
    expect(preprocessJs('@VTALS.体温?.value', '0140').source).toBe('__cross("VTALS", "体温")?.value')
    expect(preprocessJs('$Param.userId', '0190').source).toBe('__param.userId')
    expect(preprocessJs('$Score + 1', '0190').source).toBe('ctx.context.score + 1')
    expect(preprocessJs('$now()', '0031').source).toBe('__builtins.now()')
  })

  it('$Data 数字源码用方括号属性，避免非法 JS', () => {
    expect(preprocessJs('$Data.0010.value', 'X').source).toBe('__data["0010"]["value"]')
    expect(preprocessJs('$Data.TABLE.COL.score', 'X').source).toBe(
      '__data["TABLE"]["COL"]["score"]',
    )
  })

  it('对象字面量不被误伤', () => {
    expect(preprocessJs('return { operations: ops }', '0030').source).toBe('return { operations: ops }')
    expect(preprocessJs('payload: { value: bmi, text: bmi }', '0060').source).toBe(
      'payload: { value: bmi, text: bmi }',
    )
  })
})

describe('wrapper 四种形态', () => {
  const depsBase = {
    getFieldValue: () => ({ value: null, text: null }),
    getFieldsSnapshot: () => ({}),
    param: {},
    data: {},
    ctx: {
      context: {
        sheetCode: 'S',
        recordId: null,
        patientId: null,
        visitId: null,
        recordTime: null,
        status: 0,
        score: 0,
      },
      fields: {},
      param: {},
    },
    utils: {
      confirm: async () => true,
      api: { get: async () => ({}), post: async () => ({}) },
    },
    crossSheetData: {},
  }

  it('同步 return {key:value}（统一契约）', async () => {
    const result = await runJsScript("return { value: '1', text: '1' }", 'x', depsBase)
    expect(normalizeSelfChanges(result)).toEqual([
      { key: 'value', value: '1' },
      { key: 'text', value: '1' },
    ])
  })

  it('async function main(ctx) 形态', async () => {
    const result = await runJsScript(
      'async function main(ctx) { return { required: 1 } } return main(ctx);',
      'y',
      depsBase,
    )
    expect(normalizeSelfChanges(result)).toEqual([{ key: 'required', value: 1 }])
  })

  it('顶层 return await（选项脚本形态）', async () => {
    const result = await runJsScript(
      'return await Promise.resolve([{ value: "a", text: "A" }])',
      'z',
      depsBase,
    )
    expect(result).toEqual([{ value: 'a', text: 'A' }])
  })

  it('无 return 副作用脚本 → 空变更集', async () => {
    const result = await runJsScript('const x = 1;', 'z', depsBase)
    expect(normalizeSelfChanges(result)).toEqual([])
  })

  it('未知 key 告警丢弃，空对象返回空变更集', async () => {
    expect(normalizeSelfChanges({ value: '1', fieldCode: 'x' })).toEqual([{ key: 'value', value: '1' }])
    expect(normalizeSelfChanges({})).toEqual([])
  })
})

describe('选项 / SerSQL 脚本', () => {
  it('API 选项：utils.api.get 返回裸数组', async () => {
    const item = new SheetItem({
      code: 'OPT',
      caption: 'OPT',
      controlType: 'Select',
      optionSourceScript:
        "JS: return await utils.api.get('/api/catheter/options?dept=' + ($Param.deptCode || ''));",
    })
    const { runner } = makeRunner({}, { deptCode: 'ICU' }, {
      api: {
        get: async (url) => {
          expect(url).toBe('/api/catheter/options?dept=ICU')
          return [{ value: 'CVC', text: '中心静脉导管' }]
        },
        post: async () => ({ success: true }),
      },
    })
    const result = await runner.run(item, 'optionSource')
    expect(result.rawResult).toEqual([{ value: 'CVC', text: '中心静脉导管' }])
    expect(result.changes).toEqual([])
  })

  it('SerSQL 选项：服务器执行器收到原始 SQL + 上下文', async () => {
    const item = new SheetItem({
      code: 'OPT',
      caption: 'OPT',
      controlType: 'Select',
      optionSourceScript:
        'SerSQL: SELECT code AS value, name AS text FROM his_dict_catheter WHERE dept = :deptCode',
    })
    const { runner } = makeRunner({}, { deptCode: 'ICU' }, {
      serverSql: {
        query: async (sql, ctx) => {
          expect(sql).toContain('his_dict_catheter')
          expect(ctx.params.deptCode).toBe('ICU')
          // 宿主须返回现行驼峰列（或 SQL 已 AS）；引擎不再认 code/name 别名
          return [
            { value: 'CVC', text: '中心静脉导管(服务端)' },
            { value: 'PICC', text: '经外周中心静脉导管(服务端)' },
          ]
        },
      },
    })
    const result = await runner.run(item, 'optionSource')
    expect(result.rawResult).toEqual([
      expect.objectContaining({ value: 'CVC', text: '中心静脉导管(服务端)' }),
      expect.objectContaining({ value: 'PICC', text: '经外周中心静脉导管(服务端)' }),
    ])
  })

  it('SerSQL 未注入执行器 → 优雅降级', async () => {
    const item = new SheetItem({
      code: 'OPT',
      caption: 'OPT',
      controlType: 'Select',
      optionSourceScript: 'SerSQL: SELECT 1 AS value, \'x\' AS text',
    })
    const { runner } = makeRunner({}, { deptCode: 'ICU' })
    const result = await runner.run(item, 'optionSource')
    expect(result.rawResult).toBeNull()
  })
})

describe('脚本职责分离契约', () => {
  it('uiExpr 只允许 UI 属性：value 变更被丢弃并告警', async () => {
    const item = new SheetItem({
      code: 'S1',
      caption: 'S1',
      controlType: 'Text',
      uiExpr: "JS: return { visible: 1, value: 'x' };",
    })
    const { runner } = makeRunner()
    const { changes } = await runner.run(item, 'uiExpr')
    expect(changes).toEqual([{ key: 'visible', value: 1 }])
  })

  it('dataExpr 只允许数据属性：visible 变更被丢弃', async () => {
    const item = new SheetItem({
      code: 'S2',
      caption: 'S2',
      controlType: 'Text',
      dataExpr: "JS: return { value: '7', text: '7', visible: 1 };",
    })
    const { runner } = makeRunner()
    const { changes } = await runner.run(item, 'dataExpr')
    expect(changes).toEqual([
      { key: 'value', value: '7' },
      { key: 'text', value: '7' },
    ])
  })

  it('dataExpr 允许 value/text/score，options 被丢弃（归 optionSourceScript）', async () => {
    const item = new SheetItem({
      code: 'S3',
      caption: 'S3',
      controlType: 'Text',
      dataExpr: "JS: return { value: '7', options: [{ value: 'X', text: 'X' }], score: 5 };",
    })
    const { runner } = makeRunner()
    const { changes } = await runner.run(item, 'dataExpr')
    expect(changes).toEqual([
      { key: 'value', value: '7' },
      { key: 'score', value: 5 },
    ])
  })

  it('dataExpr 允许 value/text/score 数据属性', async () => {
    const item = new SheetItem({
      code: 'S3B',
      caption: 'S3B',
      controlType: 'Text',
      dataExpr: "JS: return { value: '10', text: '10分', score: 5 };",
    })
    const { runner } = makeRunner()
    const { changes } = await runner.run(item, 'dataExpr')
    expect(changes).toEqual([
      { key: 'value', value: '10' },
      { key: 'text', value: '10分' },
      { key: 'score', value: 5 },
    ])
  })
})

describe('UIExpr 动态必填', () => {
  it('{0010}.value === "1" 时 required 为真', async () => {
    const item = new SheetItem({
      code: '0050',
      caption: '条件必填',
      controlType: 'Text',
      uiExpr: 'JS: return { required: {0010}.value === "1" ? 1 : 0 };',
    })
    const on = makeRunner({ '0010': { value: '1', text: '开' } })
    expect((await on.runner.run(item, 'uiExpr')).changes).toEqual([{ key: 'required', value: 1 }])
    const off = makeRunner({ '0010': { value: '0', text: '关' } })
    expect((await off.runner.run(item, 'uiExpr')).changes).toEqual([{ key: 'required', value: 0 }])
  })
})

describe('dataExpr 分值脚本（自身值变化驱动）', () => {
  it('{self} 输入驱动阈值评分', async () => {
    const item = new SheetItem({
      code: '0105',
      caption: '评分',
      controlType: 'Text',
      dataExpr:
        "JS: const n = parseFloat({self}.value || 0); " +
        "let score = 0; if ({self}.value) { if (n < 10) score = 3; else if (n <= 30) score = 5; else score = 15; } " +
        "return { score };",
    })
    const scoreOf = async (value: string | null) =>
      (
        await makeRunner(value ? { '0105': { value, text: value } } : {}).runner.run(
          item,
          'dataExpr',
        )
      ).changes
    expect(await scoreOf('8')).toEqual([{ key: 'score', value: 3 }])
    expect(await scoreOf('10')).toEqual([{ key: 'score', value: 5 }])
    expect(await scoreOf('20')).toEqual([{ key: 'score', value: 5 }])
    expect(await scoreOf('35')).toEqual([{ key: 'score', value: 15 }])
    expect(await scoreOf(null)).toEqual([{ key: 'score', value: 0 }])
  })
})
