import { beforeAll, describe, expect, it } from 'vitest'

import { seedDemoDictData } from '../src/adapters/mock'
import { SheetEngine } from '../src/engine/sheetEngine'
import type { SheetConfigData } from '../src/types/config'

/**
 * 引擎特性测试（自包含配置；不再依赖 sheet-app-demo ALL_FEATURES）。
 */

beforeAll(async () => {
  await seedDemoDictData()
})

describe('全功能特性：preload 首次执行触发联动', () => {
  it('preload 预填值 \u2192 onFieldChange 事件 + 依赖字段自动重算', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'PRELOAD_TEST',
      name: 'preload联动测试',
      items: [
        {
          code: 'A',
          caption: 'A',
          controlType: 'Text',
          sortOrder: 1,
          preloadScript: "SELECT '5' AS value",
        },
        {
          code: 'B',
          caption: 'B',
          controlType: 'Text',
          sortOrder: 2,
          triggerFields: 'A',
          dataExpr: 'SELECT @Item.A.Value * 2 AS value',
        },
        {
          code: 'C',
          caption: 'C',
          controlType: 'Text',
          sortOrder: 3,
          triggerFields: 'B',
          dataExpr: 'SELECT @Item.B.Value + 1 AS value',
        },
      ],
    })

    const changes: string[] = []
    engine.subscribe({ onFieldChange: (code) => changes.push(code) })

    await engine.createData('PRELOAD_TEST')

    expect(engine.getFieldValue('A')).toMatchObject({ value: '5', text: '5' })
    expect(engine.getFieldValue('B')).toMatchObject({ value: '10', text: '10' })
    expect(engine.getFieldValue('C')).toMatchObject({ value: '11', text: '11' })
    expect(changes).toContain('A')
    expect(changes).toContain('B')
    expect(changes).toContain('C')
  })

  it('preload 越界 UI 操作被丢弃（仅数据操作）', async () => {
    const warnings: unknown[][] = []
    const { setLogger, resetLogger } = await import('../src/utils/logger')
    setLogger({ warn: (...args) => warnings.push(args) })
    try {
      const engine = new SheetEngine()
      engine.loadConfig({
        code: 'PRELOAD_SCOPE',
        name: 'preload越界',
        items: [
          {
            code: 'A',
            caption: 'A',
            controlType: 'Text',
            sortOrder: 1,
            preloadScript: "JS: return { value: '1', text: '1', visible: 0 };",
          },
        ],
      })
      await engine.createData('PRELOAD_SCOPE')
      expect(engine.getFieldValue('A')).toMatchObject({ value: '1', text: '1' })
      expect(engine.getFieldState('A').ui.visible).toBe(1)
      expect(warnings.some((w) => String(w[0]).includes('not allowed in preload'))).toBe(true)
    } finally {
      resetLogger()
    }
  })

  it('preload 仅 createData；草稿/归档 importJSON 不跑', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'PRELOAD_STATUS',
      name: 'preload按状态',
      items: [
        {
          code: 'A',
          caption: 'A',
          controlType: 'Text',
          sortOrder: 1,
          preloadScript: "SELECT 'from-preload' AS value",
        },
      ],
    })
    await engine.createData('PRELOAD_STATUS')
    expect(engine.getFieldValue('A')?.value).toBe('from-preload')

    await engine.setFieldValue('A', 'saved', 'saved')
    engine.saveDraft()
    const draft = engine.exportJSON()
    expect(draft.record.status).toBe(1)

    const engineDraft = new SheetEngine()
    engineDraft.loadConfig(engine.getSheet()!.toJSON())
    await engineDraft.importJSON(draft)
    expect(engineDraft.getFieldValue('A')?.value).toBe('saved')

    engineDraft.submit()
    const archived = engineDraft.exportJSON()
    expect(archived.record.status).toBe(2)

    const engineArchived = new SheetEngine()
    engineArchived.loadConfig(engine.getSheet()!.toJSON())
    await engineArchived.importJSON(archived)
    expect(engineArchived.getFieldValue('A')?.value).toBe('saved')
  })

  it('importJSON 即使 record.status=0 也不跑 preload', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'PRELOAD_IMPORT0',
      name: 'import0',
      items: [
        {
          code: 'A',
          caption: 'A',
          controlType: 'Text',
          sortOrder: 1,
          preloadScript: "SELECT 'from-preload' AS value",
        },
      ],
    })
    await engine.importJSON({
      record: { sheetCode: 'PRELOAD_IMPORT0', status: 0 },
      details: { A: { value: 'kept', text: 'kept' } },
    })
    expect(engine.getFieldValue('A')?.value).toBe('kept')
  })
})

describe('隐藏字段仍执行 dataExpr', () => {
  it('uiExpr 隐藏后 dataExpr 仍写入并随触发更新', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'HIDDEN_DATA',
      name: '隐藏仍算值',
      items: [
        {
          code: 'A',
          caption: '可见源',
          controlType: 'Text',
          sortOrder: 1,
        },
        {
          code: 'B',
          caption: '隐藏落库',
          controlType: 'Text',
          sortOrder: 2,
          triggerFields: 'A',
          uiExpr: 'SELECT 0 AS visible',
          dataExpr:
            "JS: const v = (ctx.fields.A && ctx.fields.A.value) || ''; return { value: v + '-hidden', text: v + '-hidden' };",
        },
      ],
    })
    await engine.createData('HIDDEN_DATA')
    await engine.setFieldValue('A', 'x', 'x')
    expect(engine.getFieldState('B').ui.visible).toBe(0)
    expect(engine.getFieldValue('B')?.value).toBe('x-hidden')
    const exported = engine.exportJSON()
    expect(exported.details['B']?.value).toBe('x-hidden')
  })

  it('HideClear 未配置：uiExpr 隐藏仍保留并跑 dataExpr；仅 HideClear=1 清空', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'HIDE_CLEAR',
      name: '隐藏清空',
      items: [
        {
          code: 'A',
          caption: '开关',
          controlType: 'Text',
          sortOrder: 1,
        },
        {
          code: 'B',
          caption: '条件项',
          controlType: 'Text',
          sortOrder: 2,
          triggerFields: 'A',
          uiExpr: "SELECT CASE WHEN @Item.A.Value = '1' THEN 1 ELSE 0 END AS visible",
          dataExpr: "JS: return { value: 'kept', text: 'kept' };",
        },
        {
          code: 'C',
          caption: '显式1',
          controlType: 'Text',
          sortOrder: 3,
          triggerFields: 'A',
          uiExpr: "SELECT CASE WHEN @Item.A.Value = '1' THEN 1 ELSE 0 END AS visible",
          dataExpr: "JS: return { value: 'kept', text: 'kept' };",
          extProperties: { HideClear: 1 },
        },
      ],
    })
    await engine.createData('HIDE_CLEAR')
    await engine.setFieldValue('A', '1', '1')
    expect(engine.getFieldValue('B')?.value).toBe('kept')
    expect(engine.getFieldValue('C')?.value).toBe('kept')
    await engine.setFieldValue('A', '0', '0')
    expect(engine.getFieldState('B').ui.visible).toBe(0)
    expect(engine.getFieldValue('B')?.value).toBe('kept')
    expect(engine.getFieldValue('C')?.value).toBeNull()
    expect(engine.exportJSON().details['B']?.value).toBe('kept')
    expect(engine.exportJSON().details['C']).toBeUndefined()
  })
})

describe('importJSON 与仅分值导出', () => {
  const scoreOnlyConfig: SheetConfigData = {
    code: 'IMPORT_DATAEXPR',
    name: '导入回显',
    items: [
      {
        code: 'A',
        caption: '源',
        controlType: 'Text',
        sortOrder: 1,
      },
      {
        code: 'B',
        caption: '计算',
        controlType: 'Text',
        sortOrder: 2,
        triggerFields: 'A',
        dataExpr:
          "JS: const v = (ctx.fields.A && ctx.fields.A.value) || ''; return { value: v + '-now', text: v + '-now' };",
      },
      {
        code: 'S',
        caption: '仅分',
        controlType: 'Text',
        sortOrder: 3,
        triggerFields: '$SHEET',
        dataExpr: 'JS: return { score: 8 };',
      },
    ],
  }

  it('createData 后仅分值字段也会导出', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(scoreOnlyConfig)
    await engine.createData('IMPORT_DATAEXPR')
    expect(engine.exportJSON().details['S']).toEqual({
      value: null,
      additionalText: null,
      text: null,
      score: 8,
    })
  })

  it('草稿/归档 importJSON 均保留已保存答案（不重跑 dataExpr）', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(scoreOnlyConfig)
    await engine.createData('IMPORT_DATAEXPR')
    await engine.setFieldValue('A', 'x', 'x')
    engine.saveDraft()
    const draft = engine.exportJSON()
    draft.details['B'] = { value: 'saved', text: 'saved', score: 0 }

    const opened = new SheetEngine()
    opened.loadConfig(scoreOnlyConfig)
    await opened.importJSON(draft)
    expect(opened.getFieldValue('B')?.value).toBe('saved')

    engine.submit('U1', '签')
    const archived = engine.exportJSON()
    archived.details['B'] = { value: 'frozen', text: 'frozen', score: 0 }

    const keep = new SheetEngine()
    keep.loadConfig(scoreOnlyConfig)
    await keep.importJSON(archived)
    expect(keep.getFieldValue('B')?.value).toBe('frozen')
  })

  it('preload 可覆盖刚套上的默认选项', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'PRELOAD_OVER_DEFAULT',
      name: 'preload覆盖默认',
      items: [
        {
          code: 'A',
          caption: 'A',
          controlType: 'Radio',
          sortOrder: 1,
          preloadScript: "SELECT '2' AS value, '" + "乙" + "' AS text",
          options: [
            { value: '1', text: "甲", isDefault: 1, weightedScore: 0, sortOrder: 1 },
            { value: '2', text: "乙", isDefault: 0, weightedScore: 0, sortOrder: 2 },
          ],
        },
      ],
    })
    await engine.createData('PRELOAD_OVER_DEFAULT')
    expect(engine.getFieldValue('A')).toEqual({
      value: '2',
      text: '乙',
      additionalText: null,
      score: 0,
    })
  })

  it('脚本只写 score、value/text 为空：导出、回填、总分都保留', async () => {
    const cfg: SheetConfigData = {
      code: 'SCORE_ONLY',
      name: '纯分值',
      items: [
        {
          code: 'S',
          caption: '后台分',
          controlType: 'Text',
          sortOrder: 1,
          preloadScript: 'JS: return { score: 8 };',
        },
        {
          code: 'R',
          caption: '选项分',
          controlType: 'Radio',
          sortOrder: 2,
          options: [
            { value: '1', text: "甲", isDefault: 0, weightedScore: 3, sortOrder: 1 },
          ],
        },
      ],
    }
    const engine = new SheetEngine()
    engine.loadConfig(cfg)
    await engine.createData('SCORE_ONLY')
    expect(engine.getFieldValue('S')).toMatchObject({ value: null, text: null })
    expect(engine.getSheet()?.getItem('S')?.data.score).toBe(8)
    expect(engine.getSheet()?.record.score).toBe(8)
    expect(engine.exportJSON().details['S']?.score).toBe(8)

    engine.saveDraft()
    const draft = engine.exportJSON()
    const again = new SheetEngine()
    again.loadConfig(cfg)
    await again.importJSON(draft)
    expect(again.getSheet()?.getItem('S')?.data.score).toBe(8)
    expect(again.getSheet()?.record.score).toBe(8)

    await engine.setFieldValue('R', '1', "甲")
    expect(engine.getSheet()?.getItem('R')?.data.score).toBe(3)
    expect(engine.getSheet()?.record.score).toBe(11)
    await engine.setFieldValue('R', null, null, null)
    expect(engine.getSheet()?.getItem('R')?.data.score).toBe(0)
    expect(engine.getSheet()?.getItem('S')?.data.score).toBe(8)
    expect(engine.getSheet()?.record.score).toBe(8)
  })
})

describe('操作人、草稿回显 dataExpr、归档选项', () => {
  it('setOperator 写入 create/update，submit 未传签名人则回退操作人', async () => {
    const engine = new SheetEngine({ operator: { code: 'U1', name: "李护士" } })
    engine.loadConfig({
      code: 'OP',
      name: '操作人',
      items: [{ code: 'A', caption: 'A', controlType: 'Text', sortOrder: 1 }],
    })
    await engine.createData('OP')
    expect(engine.exportJSON().record).toMatchObject({
      createBy: 'U1',
      createName: "李护士",
    })
    engine.setOperator('U2', "王医生")
    engine.saveDraft()
    expect(engine.exportJSON().record).toMatchObject({
      updateBy: 'U2',
      updateName: "王医生",
      status: 1,
    })
    engine.submit()
    expect(engine.exportJSON().record).toMatchObject({
      signerId: 'U2',
      signerName: "王医生",
      status: 2,
    })
  })

  it('草稿打开 HideClear=1 的隐藏项：不清空，保留已存值（不重跑 dataExpr）', async () => {
    const cfg: SheetConfigData = {
      code: 'DRAFT_HC',
      name: '草稿隐藏',
      items: [
        { code: 'A', caption: '开关', controlType: 'Text', sortOrder: 1 },
        {
          code: 'B',
          caption: '条件',
          controlType: 'Text',
          sortOrder: 2,
          triggerFields: 'A',
          uiExpr: "SELECT CASE WHEN @Item.A.Value = '1' THEN 1 ELSE 0 END AS visible",
          dataExpr: "JS: return { value: 'recomputed', text: 'recomputed' };",
          extProperties: { HideClear: 1 },
        },
      ],
    }
    const engine = new SheetEngine()
    engine.loadConfig(cfg)
    await engine.createData('DRAFT_HC')
    await engine.setFieldValue('A', '1', '1')
    expect(engine.getFieldValue('B')?.value).toBe('recomputed')
    engine.saveDraft()
    const draft = engine.exportJSON()
    draft.details['A'] = { value: '0', text: '0', score: 0 }
    draft.details['B'] = { value: 'saved', text: 'saved', score: 0 }

    const opened = new SheetEngine()
    opened.loadConfig(cfg)
    await opened.importJSON(draft)
    expect(opened.getFieldState('B').ui.visible).toBe(0)
    expect(opened.getFieldValue('B')?.value).toBe('saved')
  })

  it('归档仍加载 optionSource，失效码不清、补快照项回显', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'ARCH_OPT',
      name: '归档选项',
      items: [
        {
          code: 'SEL',
          caption: '选',
          controlType: 'Select',
          sortOrder: 1,
          triggerFields: '$PARAM',
          optionSourceScript: "JS: return [{ value: 'now', text: '" + "今日" + "' }];",
        },
      ],
    })
    await engine.createData('ARCH_OPT')
    engine.submit('U1', "签")
    const archived = engine.exportJSON()
    archived.details['SEL'] = { value: 'old', text: "旧项", score: 0 }

    const opened = new SheetEngine()
    opened.loadConfig(engine.getSheet()!.toJSON())
    await opened.importJSON(archived)
    const opts = opened.getFieldState('SEL').options
    expect(opts.some((o) => o.value === 'now')).toBe(true)
    expect(opts.some((o) => o.value === 'old' && o.text === "旧项")).toBe(true)
    expect(opened.getFieldValue('SEL')?.value).toBe('old')
  })

  it('草稿回显初始化不 prune：字典变更时保留已选并补快照项', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'DRAFT_OPT',
      name: '草稿选项',
      items: [
        {
          code: 'SEL',
          caption: '选',
          controlType: 'Select',
          sortOrder: 1,
          optionSourceScript: "JS: return [{ value: 'now', text: '" + "今日" + "' }];",
        },
      ],
    })
    await engine.createData('DRAFT_OPT')
    engine.saveDraft()
    const draft = engine.exportJSON()
    draft.details['SEL'] = { value: 'old', text: "旧项", score: 0 }

    const opened = new SheetEngine()
    opened.loadConfig(engine.getSheet()!.toJSON())
    await opened.importJSON(draft)
    expect(opened.getFieldValue('SEL')?.value).toBe('old')
    const opts = opened.getFieldState('SEL').options
    expect(opts.some((o) => o.value === 'old' && o.text === "旧项")).toBe(true)
  })
})

describe('exportJSON changed 标记', () => {
  it('新建回填保持 0；手改与联动后为 1；只导出变化含清空', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'CHG',
      name: '变化标记',
      items: [
        {
          code: 'SRC',
          caption: 'SRC',
          controlType: 'Text',
          sortOrder: 1,
          triggerFields: '$SHEET',
          dataExpr: "JS: return { value: 'prefill', text: 'prefill' };",
        },
        {
          code: 'OUT',
          caption: 'OUT',
          controlType: 'Text',
          sortOrder: 2,
          triggerFields: 'SRC',
          dataExpr: "JS: return { value: ({SRC}.value || '') + '-x', text: ({SRC}.value || '') + '-x' };",
        },
      ],
    })
    await engine.createData('CHG')
    expect(engine.getItem('SRC')?.data.changed).toBe(0)
    expect(engine.getItem('OUT')?.data.changed).toBe(0)
    expect(engine.exportJSON().details['SRC']?.value).toBe('prefill')
    // 新建尚未 clearChanged：即使 changedOnly 也强制全量（含 init 回填），并 warn
    const warns: unknown[][] = []
    const { setLogger, resetLogger } = await import('../src/utils/logger')
    setLogger({ warn: (...args) => warns.push(args) })
    expect(engine.exportJSON({ changedOnly: true }).details['SRC']?.value).toBe('prefill')
    expect(engine.exportJSON({ changedOnly: true }).details['OUT']?.value).toBe('prefill-x')
    resetLogger()
    expect(warns.some((a) => String(a[0]).includes('首次导出 changedOnly 无效'))).toBe(true)

    await engine.setFieldValue('SRC', 'prefill', 'prefill')
    expect(engine.getItem('SRC')?.data.changed).toBe(0)

    await engine.setFieldValue('SRC', 'u', 'u')
    expect(engine.getItem('SRC')?.data.changed).toBe(1)
    expect(engine.getItem('OUT')?.data.changed).toBe(1)
    // 仍未 clearChanged：changedOnly 依旧全量，不会只剩改过的键
    expect(engine.exportJSON({ changedOnly: true }).details['OUT']?.value).toBe('u-x')
    expect(engine.exportJSON({ changedOnly: true }).details['SRC']?.value).toBe('u')

    engine.clearChanged()
    expect(engine.getItem('SRC')?.data.changed).toBe(0)
    expect(engine.exportJSON({ changedOnly: true }).details).toEqual({})

    await engine.setFieldValue('SRC', null, null)
    expect(engine.exportJSON({ changedOnly: true }).details['SRC']).toMatchObject({
      value: null,
      text: null,
    })
    expect(engine.exportJSON({ changedOnly: true }).details['OUT']?.value).toBe('-x')

    engine.clearChanged()
    expect(engine.exportJSON({ changedOnly: true }).details).toEqual({})
    expect(engine.getFormData().details['OUT']).toBeTruthy()
  })

  it('打开草稿灌入的值保持 0', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'CHG2',
      name: '导入',
      items: [{ code: 'A', caption: 'A', controlType: 'Text', sortOrder: 1 }],
    })
    await engine.importJSON({
      record: { id: 9, sheetCode: 'CHG2', status: 1 },
      details: { A: { value: 'saved', text: 'saved', score: 0 } },
    })
    expect(engine.getItem('A')?.data.changed).toBe(0)
    expect(engine.exportJSON({ changedOnly: true }).details).toEqual({})
    expect(engine.exportJSON().details['A']?.value).toBe('saved')
  })

  it('无 id 的 import（克隆）changedOnly 仍全量，避免空 details 入库', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'CHG_CLONE',
      name: '克隆',
      items: [
        { code: 'A', caption: 'A', controlType: 'Text', sortOrder: 1 },
        { code: 'B', caption: 'B', controlType: 'Number', sortOrder: 2 },
      ],
    })
    await engine.importJSON({
      record: { sheetCode: 'CHG_CLONE', status: 0 },
      details: {
        A: { value: 'copied', text: 'copied', score: 0 },
        B: { value: '36', text: '36', score: 0 },
      },
    })
    expect(engine.getItem('A')?.data.changed).toBe(0)
    const only = engine.exportJSON({ changedOnly: true }).details
    expect(only['A']?.value).toBe('copied')
    expect(only['B']?.value).toBe('36')
  })

  it('字段 HideClear 清纯分值项也会标 changed=1', async () => {
    const engine = new SheetEngine()
    engine.loadConfig({
      code: 'CHG4',
      name: '字段清分值',
      items: [
        {
          code: 'TOGGLE',
          caption: '开关',
          controlType: 'Text',
          sortOrder: 1,
          triggerFields: '$SHEET',
          dataExpr: "JS: return { value: '1', text: '1' };",
        },
        {
          code: 'ONLY_SCORE',
          caption: '仅分',
          controlType: 'Text',
          sortOrder: 2,
          triggerFields: 'TOGGLE,$SHEET',
          uiExpr: "SELECT CASE WHEN @Item.TOGGLE.Value = '1' THEN 1 ELSE 0 END AS visible",
          dataExpr: 'JS: return { score: 8 };',
          extProperties: { HideClear: 1 },
        },
      ],
    })
    await engine.createData('CHG4')
    expect(engine.getItem('ONLY_SCORE')?.data.score).toBe(8)
    expect(engine.getItem('ONLY_SCORE')?.data.changed).toBe(0)
    engine.clearChanged()

    await engine.setFieldValue('TOGGLE', '0', '0')
    expect(engine.getItem('ONLY_SCORE')?.data.score).toBe(0)
    expect(engine.getItem('ONLY_SCORE')?.data.changed).toBe(1)
    expect(engine.exportJSON({ changedOnly: true }).details['ONLY_SCORE']).toMatchObject({
      value: null,
      text: null,
      score: 0,
    })
  })
})
