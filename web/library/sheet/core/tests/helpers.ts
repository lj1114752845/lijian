import { SheetItem } from '../src/entities/meta/SheetItem'
import type { SheetConfigData } from '../src/types/config'

/** 按字段码取字段（元数据层实体） */
export function itemOf(config: SheetConfigData, fieldCode: string): SheetItem {
  const item = config.items.find((i) => i.code === fieldCode)
  if (!item) throw new Error(`field ${fieldCode} not found in test config`)
  return new SheetItem(item)
}
