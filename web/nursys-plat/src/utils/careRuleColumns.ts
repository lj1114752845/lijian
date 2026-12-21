import { h } from 'vue'
import { NButton, NPopconfirm, NSpace, NTag } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import ConfirmDeleteButton from '../components/ConfirmDeleteButton.vue'
import { CARE_SOURCE_TYPES, parseWardScope, type CareRuleRow } from '../api/careRules'

function sourceTypeLabel(raw: string | null | undefined): string {
  const t = (raw ?? '').trim().toUpperCase()
  return CARE_SOURCE_TYPES.find((o) => o.value === t)?.value ?? (t || '—')
}

export interface CareRuleColumnHandlers {
  onEdit: (row: CareRuleRow) => void
  onToggleStatus: (row: CareRuleRow) => void
  onRemove: (row: CareRuleRow) => void
}

/** 护理规则列表列定义。 */
export function buildCareRuleColumns(handlers: CareRuleColumnHandlers): DataTableColumns<CareRuleRow> {
  return [
    { title: '编码', key: 'code', width: 160 },
    { title: '名称', key: 'name', width: 200, ellipsis: { tooltip: true } },
    {
      title: '触发源',
      key: 'sourceType',
      width: 100,
      render(row) {
        return sourceTypeLabel(row.sourceType)
      },
    },
    {
      title: '源编码',
      key: 'sourceCode',
      width: 150,
      ellipsis: { tooltip: true },
    },
    { title: '优先级', key: 'priority', width: 80 },
    {
      title: '病区',
      key: 'wardScope',
      width: 160,
      ellipsis: { tooltip: true },
      render(row) {
        const p = parseWardScope(row.wardScope)
        return p.all ? '全部' : p.codes.join(', ')
      },
    },
    {
      title: '状态',
      key: 'enabled',
      width: 80,
      render(row) {
        return h(
          NTag,
          { size: 'small', type: row.enabled === 1 ? 'success' : 'default', bordered: false },
          () => (row.enabled === 1 ? '启用' : '停用'),
        )
      },
    },
    {
      title: '操作',
      key: 'actions',
      width: 220,
      render(row) {
        return h(NSpace, { size: 12 }, () => [
          h(NButton, { size: 'small', type: 'primary', text: true, onClick: () => handlers.onEdit(row) }, () => '编辑'),
          row.enabled === 1
            ? h(
                NPopconfirm,
                { onPositiveClick: () => handlers.onToggleStatus(row) },
                {
                  trigger: () => h(NButton, { size: 'small', type: 'warning', text: true }, () => '停用'),
                  default: () => `确认停用「${row.name}」？`,
                },
              )
            : h(NButton, { size: 'small', type: 'success', text: true, onClick: () => handlers.onToggleStatus(row) }, () => '启用'),
          h(ConfirmDeleteButton, {
            content: `确认删除规则「${row.name}」？删除后不可恢复。`,
            onConfirm: () => handlers.onRemove(row),
          }),
        ])
      },
    },
  ]
}
