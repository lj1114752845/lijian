import { afterEach, describe, expect, it, vi } from 'vitest'

import { SheetItem } from '../src/entities/meta/SheetItem'
import { ScriptRunner } from '../src/script'
import {
  beginScriptCacheSession,
  endScriptCacheSession,
  isScriptCacheSessionActive,
  scriptCacheSizeForTest,
} from '../src/script/scriptCache'
import type { SheetItemData } from '../src/types/config'
import type { FieldValue } from '../src/types/record'

function blankField(): FieldValue {
  return { value: null, text: null, additionalText: null, score: 0 }
}

function makeItem(partial: Partial<SheetItemData> & Pick<SheetItemData, 'code' | 'controlType'>): SheetItem {
  return new SheetItem({
    code: partial.code,
    caption: partial.caption ?? partial.code,
    controlType: partial.controlType,
    sortOrder: partial.sortOrder ?? 10,
    optionSourceScript: partial.optionSourceScript ?? null,
    preloadScript: partial.preloadScript ?? null,
    triggerFields: partial.triggerFields ?? null,
    uiExpr: partial.uiExpr ?? null,
    dataExpr: partial.dataExpr ?? null,
    options: partial.options ?? undefined,
    extProperties: partial.extProperties ?? null,
  })
}

function makeRunner(serverSql: { query: ReturnType<typeof vi.fn> }) {
  const fields: Record<string, FieldValue> = {
    A: blankField(),
  }
  return new ScriptRunner({
    getFieldValue: (code) => fields[code] ?? blankField(),
    getFieldsSnapshot: () => ({ ...fields }),
    param: { deptCode: 'ICU' },
    getDataBag: () => ({}),
    getContext: () => ({
      sheetCode: 'T',
      recordId: null,
      patientId: 'P1',
      visitId: 'V1',
      recordTime: null,
      status: 0,
      score: 0,
    }),
    crossSheetData: {},
    serverSql: serverSql as never,
  })
}

const openTokens: number[] = []

afterEach(() => {
  while (openTokens.length > 0) {
    endScriptCacheSession(openTokens.pop()!)
  }
})

function beginTracked() {
  const t = beginScriptCacheSession()
  openTokens.push(t)
  return t
}

function endTracked(t: number) {
  const i = openTokens.lastIndexOf(t)
  if (i >= 0) openTokens.splice(i, 1)
  endScriptCacheSession(t)
}

describe('scriptCache session', () => {
  it('inactive by default; begin/end toggles and clears', () => {
    expect(isScriptCacheSessionActive()).toBe(false)
    const t = beginTracked()
    expect(isScriptCacheSessionActive()).toBe(true)
    endTracked(t)
    expect(isScriptCacheSessionActive()).toBe(false)
    expect(scriptCacheSizeForTest()).toBe(0)
  })

  it('nested begin/end: inner end does not clear outer session', () => {
    const outer = beginTracked()
    const inner = beginTracked()
    endTracked(inner)
    expect(isScriptCacheSessionActive()).toBe(true)
    endTracked(outer)
    expect(isScriptCacheSessionActive()).toBe(false)
  })

  it('ending wrong token does not close other session', () => {
    const a = beginTracked()
    const b = beginTracked()
    endTracked(a)
    expect(isScriptCacheSessionActive()).toBe(true)
    endTracked(b)
    expect(isScriptCacheSessionActive()).toBe(false)
  })

  it('same SerSQL optionSource hits cache on second run', async () => {
    const query = vi.fn(async () => [{ value: '1', text: '甲' }])
    const runner = makeRunner({ query })
    const item = makeItem({
      code: 'OPT',
      controlType: 'Select',
      optionSourceScript: 'SerSQL: SELECT 1 AS value, \'甲\' AS text',
    })

    const t = beginTracked()
    const r1 = await runner.run(item, 'optionSource')
    const r2 = await runner.run(item, 'optionSource')
    endTracked(t)

    expect(query).toHaveBeenCalledTimes(1)
    expect(r1.rawResult).toHaveLength(1)
    expect(r2.rawResult).toHaveLength(1)
    // 拷贝隔离：改 hit 不影响池内
    const opts2 = r2.rawResult as Array<{ value: string }>
    opts2.pop()
    const r3Runner = makeRunner({ query })
    const t2 = beginTracked()
    await r3Runner.run(item, 'optionSource')
    // 新 session 已 clear，会再打一次
    expect(query).toHaveBeenCalledTimes(2)
    endTracked(t2)
  })

  it('different fields snapshot does not hit', async () => {
    const query = vi.fn(async () => [{ value: '1', text: '甲' }])
    const fields: Record<string, FieldValue> = {
      A: { value: 'x', text: 'x', score: 0 },
    }
    const runner = new ScriptRunner({
      getFieldValue: (code) => fields[code] ?? blankField(),
      getFieldsSnapshot: () => ({ ...fields }),
      param: { deptCode: 'ICU' },
      getDataBag: () => ({}),
      getContext: () => ({
        sheetCode: 'T',
        recordId: null,
        patientId: 'P1',
        visitId: 'V1',
        recordTime: null,
        status: 0,
        score: 0,
      }),
      crossSheetData: {},
      serverSql: { query } as never,
    })
    const item = makeItem({
      code: 'OPT',
      controlType: 'Select',
      optionSourceScript: 'SerSQL: SELECT 1 AS value, \'甲\' AS text',
    })

    const t = beginTracked()
    await runner.run(item, 'optionSource')
    fields.A = { value: 'y', text: 'y', score: 0 }
    await runner.run(item, 'optionSource')
    endTracked(t)

    expect(query).toHaveBeenCalledTimes(2)
  })

  it('outside session does not cache', async () => {
    const query = vi.fn(async () => [{ value: '1', text: '甲' }])
    const runner = makeRunner({ query })
    const item = makeItem({
      code: 'OPT',
      controlType: 'Select',
      optionSourceScript: 'SerSQL: SELECT 1 AS value, \'甲\' AS text',
    })

    await runner.run(item, 'optionSource')
    await runner.run(item, 'optionSource')
    expect(query).toHaveBeenCalledTimes(2)
    expect(scriptCacheSizeForTest()).toBe(0)
  })
})
