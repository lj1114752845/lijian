import type { SheetConfigData, SheetItemData } from '../types/config'
import {
  collectTableSheetParentCodesFromDocument,
  isTableSheetControlType,
  isTableSheetTempConceptId,
} from '../tableSheet'
import { isCeBindableControlType } from './sanitizeConfig'
import type { CeControlSnapshot } from './types'

export interface CeConceptAlignment {
  /** CE 有 conceptId 且能在可绑 SheetItem 中找到 */
  matched: string[]
  /** CE 控件 conceptId 在 Sheet 中不存在（或不可绑） */
  orphanInCe: string[]
  /** 可绑 SheetItem / TableSheet 在 CE 中没有对应控件或表 */
  missingInCe: string[]
}

export interface AssertCeConceptAlignmentOptions {
  /**
   * 文档里已插入的 TableSheet 表（extension.parentItemCode）。
   * 不传则只按控件列表对齐（不含 TableSheet）。
   */
  tableParentItemCodes?: string[]
  /** 直接传 CE 文档时自动 collectTableSheetParentCodesFromDocument */
  document?: unknown
}

/** 启动/保存前校验：CE conceptId 与 SheetItem.code 对齐情况 */
export function assertCeConceptAlignment(
  config: SheetConfigData,
  controls: CeControlSnapshot[],
  options?: AssertCeConceptAlignmentOptions,
): CeConceptAlignment {
  const bindable = new Map<string, SheetItemData>()
  const tableItems = new Map<string, SheetItemData>()
  for (const item of config.items) {
    if (isCeBindableControlType(item.controlType)) {
      bindable.set(item.code, item)
    }
    if (isTableSheetControlType(item.controlType)) {
      tableItems.set(item.code, item)
    }
  }

  const tableCodes = new Set(
    options?.tableParentItemCodes ??
      (options?.document != null
        ? collectTableSheetParentCodesFromDocument(options.document)
        : []),
  )

  const ceIds = new Set<string>()
  const orphanInCe: string[] = []
  const matched: string[] = []

  for (const c of controls) {
    const id = c.conceptId?.trim()
    if (!id) continue
    // 表格行临时 conceptId（ts_*）不参与父单一对一对齐；操作列为文本链非 control
    if (isTableSheetTempConceptId(id)) continue
    if (ceIds.has(id)) continue
    ceIds.add(id)
    if (bindable.has(id)) matched.push(id)
    else orphanInCe.push(id)
  }

  for (const code of tableCodes) {
    if (tableItems.has(code) && !matched.includes(code)) matched.push(code)
  }

  const missingInCe: string[] = []
  for (const code of bindable.keys()) {
    if (!ceIds.has(code)) missingInCe.push(code)
  }
  for (const code of tableItems.keys()) {
    if (!tableCodes.has(code)) missingInCe.push(code)
  }

  return { matched, orphanInCe, missingInCe }
}
