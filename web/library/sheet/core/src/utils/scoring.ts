import type { SheetConfigData, SheetItemData } from '../types/config'

/**
 * 模板是否含计分项（决定 UI 是否展示「总分」）。
 *
 * 分值三层，勿混用：
 * - **配置**：`option.weightedScore`（选项加权，本函数只看这层）
 * - **运行时分项**：`SheetItem.data.score`（填写后算出，不在模板 JSON）
 * - **运行时总分**：`record.score` / 引擎 `onScoreChange`（各分项之和）
 *
 * `SheetItemData` **没有**静态 `score` 字段；对 `items[].score` 判断会计分必定错。
 */
export function configHasWeightedScores(
  config: Pick<SheetConfigData, 'items'> | null | undefined,
): boolean {
  const items = config?.items
  if (!items?.length) return false
  return items.some(itemHasWeightedScores)
}

export function itemHasWeightedScores(item: Pick<SheetItemData, 'options'>): boolean {
  return (item.options ?? []).some((o) => Number(o.weightedScore ?? 0) !== 0)
}
