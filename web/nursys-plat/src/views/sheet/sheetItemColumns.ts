import { h } from 'vue'
import { NButton, NPopconfirm, NSpace, NTag } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import type { SheetItem } from '../../api/sheet'
import { formatPersonName } from '../../utils/format'
import { flagOn, parseExtJson } from './sheetExt'

export interface SheetItemColumnHandlers {
  isReadOnly: (row: SheetItem) => boolean
  onOptions: (row: SheetItem) => void
  onEdit: (row: SheetItem) => void
  onRemove: (row: SheetItem) => void
}

/** 文书项列表列定义（含静态选项/编辑/删除入口）。 */
export function buildSheetItemColumns(handlers: SheetItemColumnHandlers): DataTableColumns<SheetItem> {
  return [
    { title: '编码', key: 'code', width: 120 },
    { title: '标题', key: 'caption', ellipsis: { tooltip: true } },
    { title: '控件', key: 'controlType', width: 110 },
    {
      title: '分组',
      key: 'groupName',
      width: 100,
      ellipsis: { tooltip: true },
      render: (row) => row.groupName || '—',
    },
    {
      title: '映射码',
      key: 'mappingCode',
      width: 120,
      ellipsis: { tooltip: true },
      render: (row) => row.mappingCode || '—',
    },
    { title: '排序', key: 'sortOrder', width: 70 },
    {
      title: '选项数',
      key: 'optionCount',
      width: 80,
      render: (row) => (row.staticOptionsAllowed ? String(row.optionCount) : '—'),
    },
    {
      title: '只读',
      key: 'readOnly',
      width: 70,
      render(row) {
        const on = handlers.isReadOnly(row)
        return h(
          NTag,
          { size: 'small', type: on ? 'warning' : 'success', bordered: false },
          () => (on ? '只读' : '可编'),
        )
      },
    },
    {
      title: '创建人',
      key: 'createName',
      width: 90,
      render: (row) => formatPersonName(row.createName),
    },
    {
      title: '更新人',
      key: 'updateName',
      width: 90,
      render: (row) => formatPersonName(row.updateName),
    },
    {
      title: '操作',
      key: 'actions',
      width: 200,
      render(row) {
        return h(NSpace, { size: 8 }, () => [
          row.staticOptionsAllowed
            ? h(
                NButton,
                {
                  size: 'small',
                  quaternary: true,
                  type: 'primary',
                  onClick: () => handlers.onOptions(row),
                },
                () => '静态选项',
              )
            : null,
          h(
            NButton,
            { size: 'small', quaternary: true, type: 'primary', onClick: () => handlers.onEdit(row) },
            () => '编辑',
          ),
          h(
            NPopconfirm,
            { onPositiveClick: () => handlers.onRemove(row) },
            {
              trigger: () =>
                h(NButton, { size: 'small', quaternary: true, type: 'error' }, () => '删除'),
              default: () => `确认删除文书项 ${row.caption}？`,
            },
          ),
        ])
      },
    },
  ]
}

/** 文书项 extProperties.ReadOnly 判定。 */
export function isSheetItemReadOnly(row: SheetItem): boolean {
  return flagOn(parseExtJson(row.extProperties).ReadOnly)
}
