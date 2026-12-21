/**
 * TableSheet → $Data.<表项code>.<列码>.{value|text|score} 列投影（按行序数组）。
 * 三层 `$Data.表.列` 在读路径上等同 `.value`（见 resolveDataProp）。
 */
import type { DataSourceBag } from '../runtime/dataBag'
import { isNumberControlType } from '../utils/numberInput'
import { tableSheetDataColumnsFromConfig } from './helpers'
import type { TableSheetSession } from './load'

/** 单列三属性数组袋 */
export type TableSheetColumnAttrBag = {
  value: unknown[]
  text: unknown[]
  score: unknown[]
}

function scoreOf(cell: { score?: number | null } | null | undefined): number | null {
  const s = cell?.score
  if (s == null) return null
  const n = Number(s)
  return Number.isFinite(n) ? n : null
}

/**
 * 从会话行快照生成属性袋：每列 `{ value, text, score }`（行序数组）。
 * 含 Hidden 派生列（不进 CE 表头）；脚本用四层路径显式选属性。
 */
export function buildTableSheetColumnDataBag(session: TableSheetSession): DataSourceBag {
  const columns = tableSheetDataColumnsFromConfig(session.config)
  const bag: DataSourceBag = {}
  for (const col of columns) {
    const isNum = isNumberControlType(col.controlType)
    const valueArr: unknown[] = []
    const textArr: unknown[] = []
    const scoreArr: unknown[] = []
    for (const row of session.rows) {
      const cell = row.engine.getFieldValue(col.code)
      const rawValue = cell?.value
      const rawText = cell?.text

      if (isNum) {
        if (rawValue == null || String(rawValue).trim() === '') {
          valueArr.push(null)
        } else {
          const n = Number(rawValue)
          valueArr.push(Number.isFinite(n) ? n : null)
        }
      } else if (rawValue != null && String(rawValue) !== '') {
        valueArr.push(String(rawValue))
      } else {
        valueArr.push('')
      }

      if (rawText != null && String(rawText) !== '') {
        textArr.push(String(rawText))
      } else if (rawValue != null && String(rawValue) !== '') {
        textArr.push(String(rawValue))
      } else {
        textArr.push('')
      }

      scoreArr.push(scoreOf(cell))
    }
    bag[col.code] = {
      value: valueArr,
      text: textArr,
      score: scoreArr,
    } satisfies TableSheetColumnAttrBag
  }
  return bag
}
