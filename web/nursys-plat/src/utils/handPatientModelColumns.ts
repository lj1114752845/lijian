import { h } from 'vue'
import { NButton, NSpace, NTag } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import ConfirmDeleteButton from '../components/ConfirmDeleteButton.vue'
import {
  HAND_FIELD_OPTIONS,
  parseFieldsJson,
  type HandPatientModel,
  type HandPatientModelRule,
} from '../api/handPatientModels'
import type { DeptLookup } from '../api/lookup'

export interface ModelColumnHandlers {
  fieldLabel: (code: string) => string
  onEdit: (row: HandPatientModel) => void
  onRemove: (row: HandPatientModel) => void
}

export function buildModelColumns(handlers: ModelColumnHandlers): DataTableColumns<HandPatientModel> {
  return [
    { title: '编码', key: 'code', width: 120 },
    { title: '名称', key: 'name', width: 140 },
    {
      title: '字段',
      key: 'fields',
      ellipsis: { tooltip: true },
      render: (row) => {
        const known = new Set<string>(HAND_FIELD_OPTIONS.map((opt) => opt.value))
        const fields = parseFieldsJson(row.fieldsJson).filter((f) => known.has(f.code))
        if (!fields.length) return '—'
        return fields.map((f) => `${handlers.fieldLabel(f.code)}${f.required ? '*' : ''}`).join('、')
      },
    },
    { title: '排序', key: 'sortOrder', width: 70 },
    {
      title: '状态',
      key: 'enabled',
      width: 80,
      render: (row) =>
        h(
          NTag,
          { size: 'small', type: row.enabled === 1 ? 'success' : 'default', bordered: false },
          () => (row.enabled === 1 ? '启用' : '停用'),
        ),
    },
    {
      title: '操作',
      key: 'actions',
      width: 150,
      render: (row) =>
        h(NSpace, { size: 8 }, () => [
          h(
            NButton,
            { size: 'small', type: 'primary', text: true, onClick: () => handlers.onEdit(row) },
            () => '编辑',
          ),
          h(ConfirmDeleteButton, {
            content: `确认删除模型「${row.name}」？仍被规则引用时不可删。`,
            onConfirm: () => handlers.onRemove(row),
          }),
        ]),
    },
  ]
}

export interface RuleColumnHandlers {
  wards: DeptLookup[]
  models: HandPatientModel[]
  onEdit: (row: HandPatientModelRule) => void
  onRemove: (row: HandPatientModelRule) => void
}

export function buildRuleColumns(handlers: RuleColumnHandlers): DataTableColumns<HandPatientModelRule> {
  return [
    {
      title: '范围',
      key: 'wardCode',
      width: 160,
      render: (row) => {
        if (!row.wardCode) return '全院'
        const w = handlers.wards.find((x) => x.code === row.wardCode)
        return w ? `${w.name}（${w.code}）` : row.wardCode
      },
    },
    {
      title: '模型',
      key: 'modelCode',
      width: 140,
      render: (row) => {
        const m = handlers.models.find((x) => x.code === row.modelCode)
        return m ? `${m.name}（${m.code}）` : row.modelCode
      },
    },
    { title: '优先级', key: 'priority', width: 80 },
    {
      title: '匹配（JSONata）',
      key: 'matchJson',
      ellipsis: { tooltip: true },
      render: (row) => {
        const t = (row.matchJson || '').trim()
        if (!t || t.toLowerCase() === 'true') return '兜底（true）'
        return t
      },
    },
    {
      title: '状态',
      key: 'enabled',
      width: 80,
      render: (row) =>
        h(
          NTag,
          { size: 'small', type: row.enabled === 1 ? 'success' : 'default', bordered: false },
          () => (row.enabled === 1 ? '启用' : '停用'),
        ),
    },
    {
      title: '操作',
      key: 'actions',
      width: 150,
      render: (row) =>
        h(NSpace, { size: 8 }, () => [
          h(
            NButton,
            { size: 'small', type: 'primary', text: true, onClick: () => handlers.onEdit(row) },
            () => '编辑',
          ),
          h(ConfirmDeleteButton, {
            content: `确认删除该匹配规则（模型 ${row.modelCode}）？`,
            onConfirm: () => handlers.onRemove(row),
          }),
        ]),
    },
  ]
}
