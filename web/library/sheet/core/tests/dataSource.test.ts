import { describe, expect, it } from 'vitest'
import { SheetEngine } from '../src/engine/sheetEngine'
import { normalizeTriggerToken } from '../src/engine/triggerTokens'
import type { SheetConfigData } from '../src/types/config'

function cfg(items: SheetConfigData['items']): SheetConfigData {
  return {
    code: 'T_DS',
    name: 'DataSource test',
    items,
  }
}

describe('DataSource + $Data + init pulses', () => {
  it('新建：DataSource 必跑，下游 $DATA.源.属性 只跑一次合并', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(
      cfg([
        {
          code: 'VITALS',
          caption: '体征源',
          controlType: 'DataSource',
          sortOrder: 1,
          dataExpr: 'JS: return { temp: 36.7, spo2: 98 };',
        },
        {
          code: 'TEMP',
          caption: '体温',
          controlType: 'Text',
          sortOrder: 2,
          triggerFields: '$DATA.VITALS.temp',
          dataExpr: 'JS: return { value: String($Data.VITALS.temp), text: String($Data.VITALS.temp) };',
        },
        {
          code: 'SPO2',
          caption: '血氧',
          controlType: 'Text',
          sortOrder: 3,
          triggerFields: '$DATA.VITALS.spo2',
          dataExpr: 'JS: return { value: String($Data.VITALS.spo2), text: String($Data.VITALS.spo2) };',
        },
      ]),
    )
    await engine.createData('T_DS', 'p1', null)
    expect(engine.getFieldValue('TEMP')?.value).toBe('36.7')
    expect(engine.getFieldValue('SPO2')?.value).toBe('98')
  })

  it('同值再写 DataSource 不触发下游', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(
      cfg([
        {
          code: 'SRC',
          caption: '源',
          controlType: 'DataSource',
          sortOrder: 1,
          triggerFields: 'TRIG',
          dataExpr: 'JS: return { n: 1 };',
        },
        {
          code: 'TRIG',
          caption: '触发',
          controlType: 'Text',
          sortOrder: 2,
        },
        {
          code: 'OUT',
          caption: '出',
          controlType: 'Text',
          sortOrder: 3,
          triggerFields: '$DATA.SRC.n',
          dataExpr: 'JS: return { value: String(($Data.SRC && $Data.SRC.n) || "") };',
        },
      ]),
    )
    await engine.createData('T_DS', 'p1', null)
    const v1 = engine.getFieldValue('OUT')?.value
    await engine.setFieldValue('TRIG', '1', '1')
    expect(engine.getFieldValue('OUT')?.value).toBe(v1)
  })

  it('$SHEET 允许 init 无其它触发也跑 dataExpr；$PARAM 脉冲可读参', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(
      cfg([
        {
          code: 'A',
          caption: 'A',
          controlType: 'Text',
          sortOrder: 1,
          triggerFields: '$SHEET',
          dataExpr: "JS: return { value: 'sheet-ok', text: 'sheet-ok' };",
        },
        {
          code: 'B',
          caption: 'B',
          controlType: 'Text',
          sortOrder: 2,
          triggerFields: '$PARAM',
          dataExpr: "JS: return { value: String($Param.CureNo || ''), text: String($Param.CureNo || '') };",
        },
        {
          code: 'C',
          caption: 'C',
          controlType: 'Text',
          sortOrder: 3,
          dataExpr: "JS: return { value: 'should-not', text: 'should-not' };",
        },
      ]),
    )
    await engine.setExternalParams({ CureNo: 'C001' })
    await engine.createData('T_DS', 'p1', null)
    expect(engine.getFieldValue('A')?.value).toBe('sheet-ok')
    expect(engine.getFieldValue('B')?.value).toBe('C001')
    expect(engine.getFieldValue('C')?.value).toBeNull()
  })

  it('回显：静默灌袋不改已存字段；$SHEET/$DATA 依赖不重跑', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(
      cfg([
        {
          code: 'VITALS',
          caption: '体征源',
          controlType: 'DataSource',
          sortOrder: 1,
          dataExpr: 'JS: return { temp: 99 };',
        },
        {
          code: 'TEMP',
          caption: '体温',
          controlType: 'Text',
          sortOrder: 2,
          triggerFields: '$DATA.VITALS.temp,$SHEET',
          dataExpr: 'JS: return { value: String($Data.VITALS?.temp ?? "none") };',
        },
        {
          code: 'INIT',
          caption: '初值',
          controlType: 'Text',
          sortOrder: 3,
          triggerFields: '$SHEET',
          dataExpr: "JS: return { value: 'sheet-ok', text: 'sheet-ok' };",
        },
      ]),
    )
    await engine.importJSON({
      record: {
        sheetCode: 'T_DS',
        status: 1,
        patientId: 'p1',
      },
      details: {
        TEMP: { value: '36.5', text: '36.5' },
        INIT: { value: 'user', text: 'user' },
      },
    })
    expect(engine.getFieldValue('TEMP')?.value).toBe('36.5')
    expect(engine.getFieldValue('INIT')?.value).toBe('user')
  })

  it('自身改值不覆盖 value（仅允许脚本写 score）', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(
      cfg([
        {
          code: 'X',
          caption: 'X',
          controlType: 'Text',
          sortOrder: 1,
          triggerFields: '$SHEET',
          dataExpr: "JS: return { value: 'from-script', text: 'from-script' };",
        },
      ]),
    )
    await engine.createData('T_DS', 'p1', null)
    expect(engine.getFieldValue('X')?.value).toBe('from-script')
    await engine.setFieldValue('X', 'user', 'user')
    expect(engine.getFieldValue('X')?.value).toBe('user')
  })

  it('$PARAM.xx：只在对应 key 变化时触发；其它 key 不变不触发', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(
      cfg([
        {
          code: 'CURE',
          caption: '诊疗号',
          controlType: 'Text',
          sortOrder: 1,
          triggerFields: '$PARAM.CureNo',
          dataExpr: "JS: return { value: String($Param.CureNo || ''), text: String($Param.CureNo || '') };",
        },
        {
          code: 'WARD',
          caption: '病区',
          controlType: 'Text',
          sortOrder: 2,
          triggerFields: '$PARAM.WardId',
          dataExpr: "JS: return { value: String($Param.WardId || ''), text: String($Param.WardId || '') };",
        },
      ]),
    )
    await engine.setExternalParams({ CureNo: 'C1', WardId: 'W1' })
    await engine.createData('T_DS', 'p1', null)
    expect(engine.getFieldValue('CURE')?.value).toBe('C1')
    expect(engine.getFieldValue('WARD')?.value).toBe('W1')

    await engine.setExternalParams({ CureNo: 'C2', WardId: 'W1' })
    expect(engine.getFieldValue('CURE')?.value).toBe('C2')
    expect(engine.getFieldValue('WARD')?.value).toBe('W1')

    await engine.setExternalParams({ CureNo: 'C2', WardId: 'W2' })
    expect(engine.getFieldValue('WARD')?.value).toBe('W2')
  })

  it('$DATA.源 中间档非法；后缀大小写须与代码一致；$DATA 关键字不敏感', () => {
    expect(normalizeTriggerToken('$DATA.VITALS')).toBeNull()
    expect(normalizeTriggerToken('$data.VITALS.temp')).toBe('$DATA.VITALS.temp')
    expect(normalizeTriggerToken('$DATA.vitals.temp')).toBe('$DATA.vitals.temp')
    expect(normalizeTriggerToken('$DATA.vitals.temp')).not.toBe('$DATA.VITALS.temp')
    expect(normalizeTriggerToken('$DATA.IO.AMT.Value')).toBe('$DATA.IO.AMT.value')
    expect(normalizeTriggerToken('$DATA.IO.AMT.score')).toBe('$DATA.IO.AMT.score')
    expect(normalizeTriggerToken('$DATA.IO.AMT.extra')).toBeNull()
  })

  it('JS 可用 $DATA 读袋（大小写不敏感）', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(
      cfg([
        {
          code: 'VITALS',
          caption: '体征源',
          controlType: 'DataSource',
          sortOrder: 1,
          dataExpr: 'JS: return { temp: 36.7 };',
        },
        {
          code: 'TEMP',
          caption: '体温',
          controlType: 'Text',
          sortOrder: 2,
          triggerFields: '$DATA.VITALS.temp',
          dataExpr: 'JS: return { value: String($DATA.VITALS.temp), text: String($DATA.VITALS.temp) };',
        },
      ]),
    )
    await engine.createData('T_DS', 'p1', null)
    expect(engine.getFieldValue('TEMP')?.value).toBe('36.7')
  })

  it('loadConfig 换模板保留 $Param；clearExternalParams 由宿主清空', async () => {
    const engine = new SheetEngine()
    engine.loadConfig(cfg([{ code: 'A', caption: 'A', controlType: 'Text', sortOrder: 1 }]))
    await engine.setExternalParams({ CureNo: 'KEEP' })
    engine.loadConfig(
      cfg([
        {
          code: 'B',
          caption: 'B',
          controlType: 'Text',
          sortOrder: 1,
          triggerFields: '$PARAM',
          dataExpr: "JS: return { value: String($Param.CureNo || ''), text: String($Param.CureNo || '') };",
        },
      ]),
    )
    await engine.createData('T_DS', 'p1', null)
    expect(engine.getFieldValue('B')?.value).toBe('KEEP')

    await engine.clearExternalParams()
    expect(engine.getFieldValue('B')?.value).toBe('')
  })
})
