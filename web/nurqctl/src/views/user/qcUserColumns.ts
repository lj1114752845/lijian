import { h } from 'vue'
import { NButton, NPopconfirm, NSpace, NTag } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import type { UserRow } from '../../api/user'
import { formatDateTime } from '../../utils/format'

export interface QcUserColumnHandlers {
  sessionUserId?: number
  roleNameOf: (code: string) => string
  onProfile: (row: UserRow) => void
  onResetPwd: (row: UserRow) => void
  onRoles: (row: UserRow) => void
  onToggleStatus: (row: UserRow) => void
}

/** 质控人员列表列定义（含行内操作）。 */
export function buildQcUserColumns(handlers: QcUserColumnHandlers): DataTableColumns<UserRow> {
  return [
    {
      title: '工号',
      key: 'empNo',
      width: 140,
      render(row) {
        return h(NSpace, { size: 6 }, () => [
          h('span', null, row.empNo),
          row.reserved ? h(NTag, { size: 'small', type: 'warning', bordered: false }, () => '内置') : null,
          row.source === 'HIS'
            ? h(NTag, { size: 'small', type: 'info', bordered: false }, () => 'HIS')
            : null,
        ])
      },
    },
    { title: '姓名', key: 'name', width: 120 },
    {
      title: '角色',
      key: 'roles',
      render(row) {
        return h(
          NSpace,
          { size: 6 },
          () =>
            row.roles.map((code) =>
              h(NTag, { size: 'small', bordered: false }, () => handlers.roleNameOf(code)),
            ),
        )
      },
    },
    {
      title: '状态',
      key: 'status',
      width: 80,
      render(row) {
        return h(
          NTag,
          { size: 'small', type: row.status === 1 ? 'success' : 'default', bordered: false },
          () => (row.status === 1 ? '启用' : '停用'),
        )
      },
    },
    { title: '最近登录', key: 'lastLoginTime', width: 150, render: (row) => formatDateTime(row.lastLoginTime) },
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
      width: 360,
      render(row) {
        const isSelf = row.id === handlers.sessionUserId
        return h(NSpace, { size: 12 }, () => [
          h(
            NButton,
            {
              size: 'small',
              type: 'primary',
              text: true,
              disabled: row.reserved,
              onClick: () => handlers.onProfile(row),
            },
            () => '维护账户信息',
          ),
          h(
            NButton,
            {
              size: 'small',
              type: 'primary',
              text: true,
              disabled: row.reserved,
              onClick: () => handlers.onResetPwd(row),
            },
            () => '重置密码',
          ),
          h(
            NButton,
            {
              size: 'small',
              type: 'primary',
              text: true,
              disabled: row.reserved || isSelf,
              onClick: () => handlers.onRoles(row),
            },
            () => '权限设置',
          ),
          row.reserved || isSelf
            ? null
            : row.status === 1
              ? h(
                  NPopconfirm,
                  {
                    onPositiveClick: () => handlers.onToggleStatus(row),
                  },
                  {
                    trigger: () =>
                      h(NButton, { size: 'small', type: 'error', text: true }, () => '停用'),
                    default: () => `确认停用账号 ${row.empNo}？`,
                  },
                )
              : h(
                  NButton,
                  { size: 'small', type: 'success', text: true, onClick: () => handlers.onToggleStatus(row) },
                  () => '启用',
                ),
        ])
      },
    },
  ]
}
