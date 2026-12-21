/**
 * 07a-H1：日项目按「日」存储，与时点（小时/分钟）无关。
 * 仅当选中日期相对上次 hydrate 的日期发生变化时才重建 dayForm；
 * 同日切换时点/分钟保留未保存草稿，避免静默丢弃。
 *
 * @param hydratedDate 上次 hydrate dayForm 时的日期（首次为 null）
 * @param selectedDate 当前选中日期
 * @returns 是否需要重建 dayForm
 */
export function shouldRehydrateDayForm(
  hydratedDate: string | null,
  selectedDate: string | null,
): boolean {
  return hydratedDate !== selectedDate
}