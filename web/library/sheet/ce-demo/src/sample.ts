/**
 * 跌倒评估 Demo 的模板与参数样例。
 * core 单测（tests/demoAgeBand.test.ts）引用本文件，需与 demo 页面数据保持一致。
 */
import type { SheetConfigData, SheetItemData } from '@sheet/core'

/** 模板头（字段项在 DEMO_ITEMS，用时拼成完整配置） */
export const DEMO_CONFIG: Omit<SheetConfigData, 'items'> = {
  code: 'DEMO_FALL_CE',
  name: '跌倒评估 Demo（全控件）',
  category: 'demo',
  enabled: 1,
}

export const DEMO_ITEMS: SheetItemData[] = [
  {
    code: 'patientName',
    caption: '姓名',
    controlType: 'Text',
    sortOrder: 10,
    preloadScript: 'SELECT $Param.PatientName AS value, $Param.PatientName AS text',
    triggerFields: '$PARAM',
    extProperties: { ReadOnly: 1 },
  },
  {
    code: 'bedNo',
    caption: '床号',
    controlType: 'Text',
    sortOrder: 15,
    preloadScript: 'SELECT $Param.BedNo AS value, $Param.BedNo AS text',
    triggerFields: '$PARAM',
    extProperties: { ReadOnly: 1 },
  },
  {
    code: 'gender',
    caption: '性别',
    controlType: 'Radio',
    sortOrder: 20,
    options: [
      { value: 'M', text: '男', weightedScore: 0 },
      { value: 'F', text: '女', weightedScore: 0 },
    ],
    preloadScript:
      "SELECT $Param.Gender AS value, CASE WHEN $Param.Gender='M' THEN '男' WHEN $Param.Gender='F' THEN '女' ELSE $Param.Gender END AS text",
    triggerFields: '$PARAM',
  },
  {
    code: 'ageBand',
    caption: '年龄段',
    controlType: 'Select',
    sortOrder: 30,
    options: [
      { value: 'lt65', text: '<65岁', weightedScore: 0 },
      { value: '65_74', text: '65–74岁', weightedScore: 1 },
      { value: 'gte75', text: '≥75岁', weightedScore: 2 },
    ],
    dataExpr: `
SELECT
  CASE
    WHEN CAST($Param.AgeYears AS INTEGER) >= 75 THEN 'gte75'
    WHEN CAST($Param.AgeYears AS INTEGER) >= 65 THEN '65_74'
    ELSE 'lt65'
  END AS value,
  CASE
    WHEN CAST($Param.AgeYears AS INTEGER) >= 75 THEN '≥75岁'
    WHEN CAST($Param.AgeYears AS INTEGER) >= 65 THEN '65–74岁'
    ELSE '<65岁'
  END AS text
`,
    triggerFields: '$PARAM,$PARAM.AgeYears',
    extProperties: { ReadOnly: 1 },
  },
  {
    code: 'assessDate',
    caption: '评估日期',
    controlType: 'DateTime',
    sortOrder: 35,
    preloadScript:
      "SELECT $formatDate($now(), 'YYYY-MM-DD HH:mm:ss') AS value, $formatDate($now(), 'YYYY-MM-DD HH:mm:ss') AS text",
  },
  {
    code: 'admitDate',
    caption: '入院日',
    controlType: 'Date',
    sortOrder: 36,
    preloadScript: 'SELECT $Param.AdmitDate AS value, $Param.AdmitDate AS text',
    dataExpr: 'SELECT $Param.AdmitDate AS value, $Param.AdmitDate AS text',
    triggerFields: '$PARAM',
    extProperties: { ReadOnly: 1 },
  },
]

export const DEMO_PARAMS = {
  PatientName: '张三',
  Gender: 'M',
  AgeYears: 78,
  AgeText: '78岁',
  BedNo: '12',
  CureNo: 'ZY20260001',
  AdmitDate: '2026-09-01',
  Diagnosis: '演示诊断',
  userId: 'n001',
  userName: '李护士',
}
