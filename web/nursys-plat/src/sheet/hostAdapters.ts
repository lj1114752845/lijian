import type {
  ApiExecutor,
  ChildSheetInfo,
  ChildSheetSource,
  RecordData,
  ServerSqlContext,
  ServerSqlExecutor,
  SheetConfigData,
  TableSheetDataSource,
  TableSheetLoadContext,
} from '@sheet/core'
import { getSheetLookupConfig, listSheetLookups } from '../api/lookup'
import { openSheetAssessment } from '../api/sheetAssessments'
import type { SheetAssessmentDetailCell } from '../api/sheetAssessments'
import { execSheetSql, proxySheetHttp } from '../api/sheet'

/** 评估打开结果 → 引擎 RecordData（TableSheet loadRecords） */
function assessmentToRecord(data: {
  id: string
  sheetCode: string
  patientId: string
  visitId?: string | null
  recordTime?: string | null
  submitTime?: string | null
  score: number
  status: 1 | 2
  details: RecordData['details']
}): RecordData {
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
    details: data.details,
  }
}

/**
 * TableSheet 数据源：子模板 lookups；行记录按 id 打开评估（缺失为 null，供本地预发 id）。
 */
export function createNursingTableSheetDataSource(
  onError?: (message: string) => void,
): TableSheetDataSource {
  return {
    async loadConfig(sheetCode: string, _ctx: TableSheetLoadContext) {
      return getSheetLookupConfig(sheetCode) as unknown as SheetConfigData
    },
    async loadRecords(ids: string[], _ctx: TableSheetLoadContext) {
      const out: Array<RecordData | null> = []
      for (const id of ids) {
        try {
          const data = await openSheetAssessment(id)
          const details: RecordData['details'] = {}
          for (const [key, cell] of Object.entries(data.details) as [string, SheetAssessmentDetailCell][]) {
            details[key] = {
              value: cell.value ?? null,
              text: cell.text ?? null,
              additionalText: cell.additionalText,
              score: cell.score,
              mappingCode: cell.mappingCode,
            }
          }
          out.push(assessmentToRecord({ ...data, details }))
        } catch (e) {
          const msg = e instanceof Error ? e.message : String(e)
          onError?.(`子记录 ${id.slice(0, 8)}…：${msg}`)
          out.push(null)
        }
      }
      return out
    },
  }
}

/**
 * 设计器子文书源：search 走启用文书列表；loadConfig 按需拉完整模板。
 * 未注入时左侧 TableSheet 显示「未接子文书源」（与文书项是否已配 childSheetCode 无关）。
 */
export function createNursingChildSheetSource(
  onError?: (message: string) => void,
): ChildSheetSource {
  let cache: ChildSheetInfo[] | null = null

  async function ensureCatalog(): Promise<ChildSheetInfo[]> {
    if (cache) return cache
    try {
      const rows = await listSheetLookups()
      cache = rows.map((s) => ({
        code: s.code,
        name: s.name,
        category: s.category,
      }))
    } catch (e) {
      const msg = e instanceof Error ? e.message : String(e)
      onError?.(`子文书列表：${msg}`)
      cache = []
    }
    return cache
  }

  return {
    async search(keyword: string) {
      const infos = await ensureCatalog()
      const k = keyword.trim().toLowerCase()
      if (!k) return infos.slice()
      return infos.filter(
        (i) =>
          i.code.toLowerCase().includes(k) ||
          i.name.toLowerCase().includes(k) ||
          String(i.category ?? '')
            .toLowerCase()
            .includes(k),
      )
    },
    async loadConfig(sheetCode: string) {
      return getSheetLookupConfig(sheetCode) as unknown as SheetConfigData
    },
  }
}

/** 文书引擎宿主：SerSQL → 后端 /sheet-runtime/sql */
export function createNursingServerSql(
  onError?: (message: string) => void,
): ServerSqlExecutor {
  return {
    async query(sql: string, context: ServerSqlContext) {
      const res = await execSheetSql({
        sql,
        params: context.params as Record<string, unknown>,
        fields: context.fields as unknown as Record<string, unknown>,
        crossSheetData: context.crossSheetData as unknown as Record<string, unknown>,
      })
      if (res.error) {
        onError?.(res.error)
      }
      return res.rows ?? []
    },
  }
}

/**
 * 文书引擎宿主：utils.api → 后端 /sheet-runtime/http（白名单 /api）
 * 若脚本传相对路径如 /api/lookups/... 可直接代理。
 */
export function createNursingApiExecutor(
  onError?: (message: string) => void,
): ApiExecutor {
  return {
    async get(url: string) {
      const res = await proxySheetHttp({ method: 'GET', url })
      if (res.error) {
        onError?.(res.error)
        return Promise.reject(new Error(res.error))
      }
      // 本服务 ApiResult 外壳时解包 data
      const body = res.data
      if (body && typeof body === 'object' && 'code' in body) {
        const wrapped = body as { code: number; data?: unknown }
        if (wrapped.code === 1) return wrapped.data
      }
      return body
    },
    async post(url: string, data?: unknown) {
      const res = await proxySheetHttp({ method: 'POST', url, body: data })
      if (res.error) {
        onError?.(res.error)
        return Promise.reject(new Error(res.error))
      }
      const body = res.data
      if (body && typeof body === 'object' && 'code' in body) {
        const wrapped = body as { code: number; data?: unknown }
        if (wrapped.code === 1) return wrapped.data
      }
      return body
    },
  }
}
