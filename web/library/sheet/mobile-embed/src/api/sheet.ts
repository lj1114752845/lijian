import { request } from './http'
import type { RecordData, SheetConfigData } from '@sheet/core'

export type SheetConfig = SheetConfigData

export interface SheetAssessmentDetailCell {
  value?: string | null
  text?: string | null
  additionalText?: string | null
  score?: number | null
  mappingCode?: string | null
}

export interface SheetAssessmentData {
  id: string
  sheetCode: string
  sheetName?: string | null
  patientId: string
  visitId?: string | null
  cureNo: string
  recordTime?: string | null
  submitTime?: string | null
  score: number
  status: 1 | 2
  details: Record<string, SheetAssessmentDetailCell>
}

export interface CareMeasureItem {
  itemCode: string
  itemName: string
  freq?: string | null
  execType?: string
  /** 仅间隔措施的本就诊累计生成上限；null/-1=不限；ST 为 null */
  execLimit: number | null
  exists: boolean
  executed: boolean
}

export interface CareMeasurePrompt {
  ruleCode: string
  tplCode: string
  tplName: string
  reason?: string | null
  items: CareMeasureItem[]
}

export interface SheetAssessmentId {
  id: string
  /** 归档命中可选措施提示时返回 */
  measurePrompt?: CareMeasurePrompt | null
}

export function getSheetLookupConfig(code: string): Promise<SheetConfig> {
  return request(`/lookups/sheets/${encodeURIComponent(code)}/config`)
}

export function openSheetAssessment(id: string): Promise<SheetAssessmentData> {
  return request(`/sheet-assessments/${encodeURIComponent(id)}`)
}

export interface SheetAssessmentChildRecord {
  id: string
  sheetCode: string
  score?: number | null
  recordTime?: string | null
  details: Record<string, SheetAssessmentDetailCell>
  detailsMerge?: boolean
}

export function saveSheetAssessmentDraft(body: {
  id?: string | null
  sheetCode: string
  patientId: string
  cureNo: string
  visitId?: string | null
  score?: number | null
  details: Record<string, SheetAssessmentDetailCell>
  detailsMerge?: boolean
  subSheets?: Record<string, SheetAssessmentChildRecord[]> | null
}): Promise<SheetAssessmentId> {
  return request('/sheet-assessments/draft', {
    method: 'PUT',
    body: JSON.stringify(body),
  })
}

export function submitSheetAssessment(body: {
  id?: string | null
  sheetCode?: string | null
  patientId?: string | null
  cureNo?: string | null
  visitId?: string | null
  score?: number | null
  details?: Record<string, SheetAssessmentDetailCell> | null
  detailsMerge?: boolean
  nurseTaskId?: string | null
  bloodBagId?: string | null
  bloodAction?: string | null
  bloodProofs?: { expect: string; value: string }[] | null
  subSheets?: Record<string, SheetAssessmentChildRecord[]> | null
}): Promise<SheetAssessmentId> {
  return request('/sheet-assessments/submit', {
    method: 'POST',
    body: JSON.stringify(body),
  })
}

export function execSheetSql(payload: {
  sql: string
  params?: Record<string, unknown>
  fields?: Record<string, unknown>
  crossSheetData?: Record<string, unknown>
}): Promise<{ rows: Record<string, unknown>[]; error?: string | null }> {
  return request('/sheet-runtime/sql', { method: 'POST', body: JSON.stringify(payload) })
}

export function proxySheetHttp(payload: {
  method: string
  url: string
  body?: unknown
}): Promise<{ status: number; data?: unknown; error?: string | null }> {
  return request('/sheet-runtime/http', { method: 'POST', body: JSON.stringify(payload) })
}

/** 评估打开结果 → 引擎 RecordData */
export function assessmentToRecord(data: SheetAssessmentData): RecordData {
  return {
    record: {
      id: data.id as unknown as number,
      sheetCode: data.sheetCode,
      patientId: data.patientId,
      visitId: data.visitId,
      recordTime: data.recordTime,
      submitTime: data.submitTime,
      score: data.score,
      status: data.status,
    },
    details: data.details as RecordData['details'],
  }
}

export function recordToDetails(data: RecordData): Record<string, SheetAssessmentDetailCell> {
  const details: Record<string, SheetAssessmentDetailCell> = {}
  for (const [code, cell] of Object.entries(data.details || {})) {
    details[code] = {
      value: cell.value,
      text: cell.text,
      additionalText: cell.additionalText,
      score: cell.score,
      mappingCode: cell.mappingCode,
    }
  }
  return details
}

/** composeExport 的 subSheets → 评估 API 子行载荷 */
export function recordToSubSheets(
  data: RecordData,
): Record<string, SheetAssessmentChildRecord[]> | undefined {
  const subs = data.subSheets
  if (!subs) return undefined
  const out: Record<string, SheetAssessmentChildRecord[]> = {}
  for (const [itemCode, rows] of Object.entries(subs)) {
    const list: SheetAssessmentChildRecord[] = []
    for (const row of rows ?? []) {
      const id = String(row.record?.id ?? '').trim()
      const sheetCode = String(row.record?.sheetCode ?? '').trim()
      if (!id || !sheetCode) continue
      list.push({
        id,
        sheetCode,
        score: row.record?.score ?? null,
        details: recordToDetails(row),
        detailsMerge: false,
      })
    }
    if (list.length) out[itemCode] = list
  }
  return Object.keys(out).length ? out : undefined
}
