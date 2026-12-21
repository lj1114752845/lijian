/**
 * 质控检查列表列：计划组内病区行、检查表、执行人模板。
 */
import { h } from 'vue'
import { NButton, NSpace, NTag, type DataTableColumns } from 'naive-ui'
import type { QcCheckAssigneeTpl, QcCheckPlan, QcChecklist } from '../../api/check'
import { isOverdueUnstarted } from '../../utils/checkPlanSchedule'
import type { checkPlanStatusType } from '../../utils/checkStatusTag'

type StatusTypeFn = typeof checkPlanStatusType

export function buildPlanColumns(opts: {
  statusType: StatusTypeFn
  openDetail: (id: number) => void
  openStartSingle: (row: QcCheckPlan) => void
  onCancel: (row: QcCheckPlan) => void
}): DataTableColumns<QcCheckPlan> {
  return [
    { title: '单号', key: 'planNo', width: 140, ellipsis: { tooltip: true } },
    {
      title: '病区',
      key: 'wardCode',
      width: 120,
      render: (r) => r.wardName || r.wardCode || '—',
    },
    {
      title: '执行人',
      key: 'assigneeName',
      width: 100,
      render: (r) => r.assigneeName || '—',
    },
    {
      title: '状态',
      key: 'status',
      width: 150,
      render: (r) => {
        const tags = [
          h(
            NTag,
            { size: 'small', type: opts.statusType(r.status), bordered: false },
            () => r.statusLabel,
          ),
        ]
        if (isOverdueUnstarted(r.status, r.plannedDate)) {
          tags.push(h(NTag, { size: 'small', type: 'error', bordered: false }, () => '逾期未开'))
        }
        return h(NSpace, { size: 4 }, () => tags)
      },
    },
    {
      title: '操作',
      key: 'ops',
      width: 160,
      render: (r) => {
        const btns = [
          h(
            NButton,
            {
              size: 'tiny',
              text: true,
              type: 'primary',
              onClick: () => opts.openDetail(r.id),
            },
            () => '详情',
          ),
        ]
        if (r.status === 'PLANNED') {
          btns.push(
            h(
              NButton,
              { size: 'tiny', type: 'info', onClick: () => opts.openStartSingle(r) },
              () => '开始',
            ),
            h(
              NButton,
              { size: 'tiny', tertiary: true, type: 'warning', onClick: () => opts.onCancel(r) },
              () => '取消',
            ),
          )
        }
        return h(NSpace, { size: 4 }, () => btns)
      },
    },
  ]
}

export function buildChecklistColumns(opts: {
  openEdit: (id: number) => void
  onDelete: (row: QcChecklist) => void
}): DataTableColumns<QcChecklist> {
  return [
    { title: '编码', key: 'code', width: 140 },
    { title: '名称', key: 'name', minWidth: 160, ellipsis: { tooltip: true } },
    { title: '模式', key: 'modeLabel', width: 110 },
    {
      title: '标准锚点',
      key: 'standardRef',
      width: 160,
      ellipsis: { tooltip: true },
      render: (r) => r.standardRef || '—',
    },
    { title: '条目', key: 'itemCount', width: 70 },
    {
      title: '状态',
      key: 'enabled',
      width: 80,
      render: (r) =>
        h(
          NTag,
          { size: 'small', type: r.enabled ? 'success' : 'default', bordered: false },
          () => (r.enabled ? '启用' : '停用'),
        ),
    },
    {
      title: '操作',
      key: 'ops',
      width: 140,
      render: (r) =>
        h(NSpace, { size: 4 }, () => [
          h(
            NButton,
            {
              size: 'tiny',
              text: true,
              type: 'primary',
              onClick: () => opts.openEdit(r.id),
            },
            () => '编辑',
          ),
          h(
            NButton,
            { size: 'tiny', tertiary: true, type: 'error', onClick: () => opts.onDelete(r) },
            () => '删',
          ),
        ]),
    },
  ]
}

export function buildTplColumns(opts: {
  onApply: (id: number) => void
  onDelete: (row: QcCheckAssigneeTpl) => void
}): DataTableColumns<QcCheckAssigneeTpl> {
  return [
    { title: '名称', key: 'name', minWidth: 160, ellipsis: { tooltip: true } },
    { title: '病区数', key: 'itemCount', width: 80 },
    {
      title: '备注',
      key: 'remark',
      minWidth: 120,
      ellipsis: { tooltip: true },
      render: (r) => r.remark || '—',
    },
    {
      title: '操作',
      key: 'ops',
      width: 140,
      render: (r) =>
        h(NSpace, { size: 4 }, () => [
          h(
            NButton,
            {
              size: 'tiny',
              text: true,
              type: 'primary',
              onClick: () => opts.onApply(r.id),
            },
            () => '套用',
          ),
          h(
            NButton,
            { size: 'tiny', tertiary: true, type: 'error', onClick: () => opts.onDelete(r) },
            () => '删',
          ),
        ]),
    },
  ]
}

export function groupStatusSummary(plans: Array<{ status: string; statusLabel?: string }>): string {
  const counts = new Map<string, number>()
  for (const p of plans) {
    const label = p.statusLabel || p.status
    counts.set(label, (counts.get(label) || 0) + 1)
  }
  return [...counts.entries()].map(([k, n]) => `${k} ${n}`).join(' · ')
}
