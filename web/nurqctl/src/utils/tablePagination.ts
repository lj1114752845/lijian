import { reactive } from 'vue'

/** 客户端分页：NDataTable 自动按 page/pageSize 切片，表头在 max-height/flex-height 下固定。 */
export function createTablePagination(pageSize = 20) {
  const pagination = reactive({
    page: 1,
    pageSize,
    showSizePicker: true,
    pageSizes: [20, 50, 100] as number[],
    prefix({ itemCount }: { itemCount?: number }) {
      return `共 ${itemCount ?? 0} 条`
    },
    onChange(page: number) {
      pagination.page = page
    },
    onUpdatePageSize(size: number) {
      pagination.pageSize = size
      pagination.page = 1
    },
  })
  return pagination
}

/** 数据源变更后回到第 1 页，避免空页。 */
export function resetTablePage(pagination: { page: number }) {
  pagination.page = 1
}
