import type { ControlType, ItemExtPropertiesData, SheetConfigData, SheetItemData } from '../types/config'

/**
 * CE 轨：可绑到 canvas-editor 控件的 SheetItem 类型（conceptId = item.code）。
 * Date / DateTime / Time 均映到 CE `date`，靠 dateFormat 区分。
 * DataSource / Hidden / TableSheet 仍留在配置与引擎中，但不进 CE 一对一双向同步
 *（TableSheet 由子表桥按 tempCode 投影；Hidden 仅落库存储）。
 */
export const CE_BINDABLE_CONTROL_TYPES = [
  'Text',
  'Number',
  'Memo',
  'Date',
  'DateTime',
  'Time',
  'Bool',
  'Select',
  'Combobox',
  'MultiSelect',
  'Radio',
  'Checkbox',
] as const satisfies readonly ControlType[]

export type CeBindableControlType = (typeof CE_BINDABLE_CONTROL_TYPES)[number]

const BINDABLE = new Set<string>(CE_BINDABLE_CONTROL_TYPES)

/** 是否应与 canvas-editor 控件做双向绑定 */
export function isCeBindableControlType(controlType: ControlType | string): boolean {
  return BINDABLE.has(controlType)
}

/**
 * CE 轨配置清洗（不改动护理用旧模板语义的「硬删类型」；仅剥离显隐清值扩展）。
 * - 去掉 Hide / HideClear
 * - 拷贝 items / options / ext，避免 CE 改 options 污染宿主传入对象
 */
export function sanitizeConfigForCe(config: SheetConfigData): SheetConfigData {
  return {
    ...config,
    extProperties: config.extProperties ? { ...config.extProperties } : config.extProperties,
    items: config.items.map(cloneItemForCe),
  }
}

function cloneItemForCe(item: SheetItemData): SheetItemData {
  const ext: ItemExtPropertiesData | null | undefined = item.extProperties
    ? { ...item.extProperties }
    : item.extProperties
  if (ext) {
    delete ext.Hide
    delete ext.HideClear
  }
  return {
    ...item,
    extProperties: ext,
    options: item.options?.map((o) => ({ ...o })),
  }
}
