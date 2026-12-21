import { computed, h } from 'vue'
import { NButton, NPopconfirm, NSpace, NTag } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import type { UserRow } from '../../api/user'
import { formatDateTime } from '../../utils/format'

interface UserColumnDeps {
  currentUserId: () => number | undefined
  roleNameOf: (code: string) => string
  openProfile: (row: UserRow) => void
  openResetPwd: (row: UserRow) => void
  openRoles: (row: UserRow) => void
  toggleStatus: (row: UserRow) => void
}

/** 护理人员列表列定义：只做渲染，动作通过回调用页面/动作层处理。 */
export function useUserColumns(deps: UserColumnDeps) {
  return computed<DataTableColumns<UserRow>>(() => [
    {
      title: '工号',
      key: 'empNo',
      width: 140,
      render(row) {
        return h(NSpace, { size: 6 }, () => [
          h('span', null, row.empNo),
          row.reserved
            ? h(NTag, { size: 'small', type: 'warning', bordered: false }, () => '内置')
            : null,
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
              h(NTag, { size: 'small', bordered: false }, () => deps.roleNameOf(code)),
            ),
        )
      },
    },
    {
      title: '关联科室',
      key: 'scopeDeptNames',
      minWidth: 160,
      ellipsis: { tooltip: true },
      render(row) {
        const names = row.scopeDeptNames?.filter(Boolean) ?? []
        if (!names.length) return row.defaultDeptName || '—'
        if (names.length <= 2) return names.join('、')
        return `${names.slice(0, 2).join('、')} 等${names.length}个`
      },
    },
    {
      title: '默认',
      key: 'defaultDeptName',
      width: 110,
      render: (row) => row.defaultDeptName || '—',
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
    {
      title: '最近登录',
      key: 'lastLoginTime',
      width: 150,
      render: (row) => formatDateTime(row.lastLoginTime),
    },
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
        const isSelf = row.id === deps.currentUserId()
        return h(NSpace, { size: 12 }, () => [
          h(
            NButton,
            {
              size: 'small',
              type: 'primary',
              text: true,
              disabled: row.reserved,
              onClick: () => deps.openProfile(row),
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
              onClick: () => deps.openResetPwd(row),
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
              onClick: () => deps.openRoles(row),
            },
            () => '权限设置',
          ),
          row.reserved || isSelf
            ? null
            : row.status === 1
              ? h(
                  NPopconfirm,
                  { onPositiveClick: () => deps.toggleStatus(row) },
                  {
                    trigger: () =>
                      h(NButton, { size: 'small', type: 'error', text: true }, () => '停用'),
                    default: () => `确认停用账号 ${row.empNo}？`,
                  },
                )
              : h(
                  NButton,
                  {
                    size: 'small',
                    type: 'success',
                    text: true,
                    onClick: () => deps.toggleStatus(row),
                  },
                  () => '启用',
                ),
        ])
      },
    },
  ])
}
