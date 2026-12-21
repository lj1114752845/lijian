import { h } from 'vue'
import { NButton, NPopconfirm, NSpace, NTag } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import ConfirmDeleteButton from '../components/ConfirmDeleteButton.vue'
import type { RoleVo } from '../api/user'

export interface RoleColumnHandlers {
  isReservedRole: (row: RoleVo) => boolean
  onEdit: (row: RoleVo) => void
  onPerms: (row: RoleVo) => void
  onToggleStatus: (row: RoleVo) => void
  onRemove: (row: RoleVo) => void
}

/** 角色列表列定义（内置角色禁改/禁停/禁删）。 */
export function buildRoleColumns(handlers: RoleColumnHandlers): DataTableColumns<RoleVo> {
  return [
    {
      title: '编码',
      key: 'code',
      width: 140,
      render(row) {
        return h(
          NSpace,
          { size: 6 },
          () => [
            h('span', null, row.code),
            handlers.isReservedRole(row)
              ? h(NTag, { size: 'small', type: 'warning', bordered: false }, () => '内置')
              : null,
          ],
        )
      },
    },
    { title: '名称', key: 'name', width: 140 },
    {
      title: '绑定账号',
      key: 'userCount',
      width: 90,
      render: (row) => (row.userCount > 0 ? String(row.userCount) : '—'),
    },
    {
      title: '权限点',
      key: 'permissions',
      width: 90,
      render: (row) => String(row.permissionIds.length),
    },
    { title: '排序', key: 'sortOrder', width: 70 },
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
    { title: '备注', key: 'remark', render: (row) => row.remark || '—' },
    {
      title: '创建人',
      key: 'createName',
      width: 90,
      render: (row) => row.createName || '—',
    },
    {
      title: '更新人',
      key: 'updateName',
      width: 90,
      render: (row) => row.updateName || '—',
    },
    {
      title: '操作',
      key: 'actions',
      width: 250,
      render(row) {
        return h(NSpace, { size: 12 }, () => [
          h(
            NButton,
            {
              size: 'small',
              type: 'primary',
              text: true,
              disabled: handlers.isReservedRole(row),
              onClick: () => handlers.onEdit(row),
            },
            () => '编辑',
          ),
          h(
            NButton,
            {
              size: 'small',
              type: 'primary',
              text: true,
              disabled: handlers.isReservedRole(row),
              onClick: () => handlers.onPerms(row),
            },
            () => '权限设置',
          ),
          handlers.isReservedRole(row)
            ? null
            : row.enabled === 1
              ? h(
                  NPopconfirm,
                  { onPositiveClick: () => handlers.onToggleStatus(row) },
                  {
                    trigger: () =>
                      h(NButton, { size: 'small', type: 'warning', text: true }, () => '停用'),
                    default: () => `确认停用角色 ${row.name}？停用后账号不再拥有该角色权限。`,
                  },
                )
              : h(
                  NButton,
                  { size: 'small', type: 'success', text: true, onClick: () => handlers.onToggleStatus(row) },
                  () => '启用',
                ),
          row.userCount > 0 || handlers.isReservedRole(row)
            ? null
            : h(ConfirmDeleteButton, {
                content: `确认删除角色「${row.name}」？删除后不可恢复。`,
                onConfirm: () => handlers.onRemove(row),
              }),
        ])
      },
    },
  ]
}
