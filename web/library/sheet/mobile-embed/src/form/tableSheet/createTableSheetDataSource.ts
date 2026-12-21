import type { RecordData, TableSheetDataSource, TableSheetLoadContext } from '@sheet/core'

import {
  assessmentToRecord,
  getSheetLookupConfig,
  openSheetAssessment,
} from '../../api/sheet'

/** 移动端：子模板走 lookups；行记录按 id 打开评估（缺失为 null） */
export function createTableSheetDataSource(
  onError?: (message: string) => void,
): TableSheetDataSource {
  return {
    async loadConfig(sheetCode: string, _ctx: TableSheetLoadContext) {
      return getSheetLookupConfig(sheetCode)
    },
    async loadRecords(ids: string[], _ctx: TableSheetLoadContext) {
      const out: Array<RecordData | null> = []
      for (const id of ids) {
        try {
          const data = await openSheetAssessment(id)
          out.push(assessmentToRecord(data))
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
