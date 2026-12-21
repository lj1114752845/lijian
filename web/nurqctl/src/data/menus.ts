export interface AppMenu {
  path: string
  name: string
  title: string
  /** 键名与 nursing `menuIcons` 对齐；见 `menuIconOf` */
  icon: string
  /** 对应 sys_permission.code；父级「数据维护」不写，有任一子菜单即可显示 */
  permission?: string
  children?: AppMenu[]
}

export const appMenus: AppMenu[] = [
  { path: '/home', name: 'home', title: '首页', icon: 'home', permission: 'qc:access' },
  {
    path: '/adverse',
    name: 'adverse',
    title: '不良事件',
    icon: 'alert',
    permission: 'qc:adverse:view',
  },
  {
    path: '/check',
    name: 'check',
    title: '质控检查',
    icon: 'clipboard',
    permission: 'qc:check:view',
  },
  {
    path: '/risk',
    name: 'risk',
    title: '高危风险',
    icon: 'risk',
    permission: 'qc:risk:view',
  },
  {
    path: '/kpi',
    name: 'kpi',
    title: '质量指标',
    icon: 'stats',
    permission: 'qc:kpi:view',
  },
  {
    path: '/notice',
    name: 'noticeSend',
    title: '通知管理',
    icon: 'alert',
    permission: 'notice:send-ward',
  },
  {
    path: '/maintain/users',
    name: 'userMaintain',
    title: '质控人员',
    icon: 'user',
    permission: 'qc:user:manage',
  },
]

export function hasPermission(
  permissions: string[] | undefined,
  code: string | undefined,
  reserved?: boolean,
): boolean {
  if (!code) return true
  if (reserved) return true
  return Boolean(permissions?.includes(code))
}

export function filterMenus(
  menus: AppMenu[],
  permissions: string[] | undefined,
  reserved?: boolean,
): AppMenu[] {
  return menus.flatMap((item) => {
    if (item.children) {
      const children = filterMenus(item.children, permissions, reserved)
      if (children.length === 0) return []
      return [{ ...item, children }]
    }
    return hasPermission(permissions, item.permission, reserved) ? [item] : []
  })
}

export function firstAllowedPath(permissions?: string[], reserved?: boolean): string {
  const visible = filterMenus(appMenus, permissions, reserved)
  const leaves = visible.flatMap((item) => (item.children ? item.children : [item]))
  return leaves[0]?.path ?? '/no-access'
}
