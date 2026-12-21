export interface AppMenu {
  path: string
  name: string
  title: string
  icon: string
  /** 对应 sys_permission.code；父级分组不写，有任一子菜单即可显示 */
  permission?: string
  /** 任一满足即可显示（与 permission 二选一；优先本字段） */
  permissions?: string[]
  children?: AppMenu[]
}

export const appMenus: AppMenu[] = [
  { path: '/beds', name: 'beds', title: '床位卡', icon: 'bed', permission: 'beds:view' },
  { path: '/tasks', name: 'wardTasks', title: '护理任务', icon: 'task', permission: 'clinical:tasks' },
  { path: '/bedside', name: 'wardBedside', title: '床旁执行', icon: 'pda', permission: 'clinical:bedside' },
  { path: '/records', name: 'wardRecords', title: '护理记录', icon: 'form', permission: 'clinical:records' },
  { path: '/vitals', name: 'wardVitals', title: '体温单', icon: 'temp', permission: 'clinical:vitals' },
  { path: '/handover', name: 'handover', title: '护理交班', icon: 'handover', permission: 'handover:view' },
  { path: '/transfusion', name: 'wardTransfusion', title: '输血', icon: 'list', permission: 'clinical:bedside' },
  { path: '/orders', name: 'wardOrders', title: '医嘱', icon: 'list', permission: 'clinical:orders' },
  { path: '/reports', name: 'wardReports', title: '检查检验', icon: 'lab', permission: 'clinical:reports' },
  { path: '/notices', name: 'noticeCenter', title: '通知管理', icon: 'alert', permission: 'notice:send' },
  {
    path: '/qc',
    name: 'qc',
    title: '质控记录',
    icon: 'clipboard',
    children: [
      {
        path: '/qc-tasks',
        name: 'qcTasks',
        title: '质控任务',
        icon: 'shield-check',
        permission: 'clinical:qc-tasks',
      },
      {
        path: '/adverse-reports',
        name: 'adverseReports',
        title: '上报记录',
        icon: 'alert',
        /** 我的上报 / 本病区：任一即可进；本病区须 clinical:qc-adverse-ward */
        permissions: ['clinical:qc-adverse', 'clinical:qc-adverse-ward'],
      },
      {
        path: '/check-issues',
        name: 'myCheckIssues',
        title: '质控检查',
        icon: 'check-form',
        permission: 'clinical:qc-check',
      },
      {
        path: '/risk-measures',
        name: 'myRiskMeasures',
        title: '高危风险',
        icon: 'alert-circle',
        permission: 'clinical:qc-risk',
      },
      {
        path: '/kpi-alerts',
        name: 'myKpiAlerts',
        title: '指标关注',
        icon: 'heartbeat',
        permission: 'clinical:qc-kpi',
      },
    ],
  },
  {
    path: '/labels',
    name: 'labels',
    title: '标签打印',
    icon: 'wristband',
    children: [
      {
        path: '/labels/wristband',
        name: 'wristbandPrint',
        title: '腕带打印',
        icon: 'wristband',
        permission: 'clinical:label-wrist',
      },
      {
        path: '/labels/bed-card',
        name: 'bedCardPrint',
        title: '床位卡打印',
        icon: 'bed',
        permission: 'clinical:label-bed-card',
      },
    ],
  },
  {
    path: '/resources',
    name: 'resources',
    title: '资源管理',
    icon: 'media',
    children: [
      {
        path: '/resources/edu',
        name: 'eduResourceMaintain',
        title: '宣教资源',
        icon: 'media',
        permission: 'edu:manage',
      },
    ],
  },
  {
    path: '/maintain',
    name: 'maintain',
    title: '病区维护',
    icon: 'maintain',
    children: [
      {
        path: '/maintain/handover-shifts',
        name: 'handoverShiftTpl',
        title: '交班班次',
        icon: 'handover',
        permission: 'handover:config',
      },
      {
        path: '/maintain/med-teams',
        name: 'medTeamMaintain',
        title: '医疗组',
        icon: 'people',
        permission: 'med-team:manage',
      },
      {
        path: '/maintain/users',
        name: 'userMaintain',
        title: '护理人员',
        icon: 'user',
        permission: 'clinical:user:manage',
      },
    ],
  },
]

/** reserved 超管不受权限码限制；普通账号比对 permissions */
export function hasPermission(
  permissions: string[] | undefined,
  code: string | undefined,
  reserved?: boolean,
): boolean {
  if (!code) return true
  if (reserved) return true
  return Boolean(permissions?.includes(code))
}

/** 任一权限码满足即可 */
export function hasAnyPermission(
  permissions: string[] | undefined,
  codes: string[] | undefined,
  reserved?: boolean,
): boolean {
  if (!codes?.length) return true
  if (reserved) return true
  return codes.some((c) => hasPermission(permissions, c, reserved))
}

function menuVisible(
  item: AppMenu,
  permissions: string[] | undefined,
  reserved?: boolean,
): boolean {
  if (item.permissions?.length) {
    return hasAnyPermission(permissions, item.permissions, reserved)
  }
  return hasPermission(permissions, item.permission, reserved)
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
    return menuVisible(item, permissions, reserved) ? [item] : []
  })
}

export function firstAllowedPath(permissions: string[] | undefined, reserved?: boolean): string {
  const visible = filterMenus(appMenus, permissions, reserved)
  const leaves = visible.flatMap((item) => (item.children ? item.children : [item]))
  return leaves[0]?.path ?? '/no-access'
}

export function isAllowedPath(
  path: string,
  permissions: string[] | undefined,
  reserved?: boolean,
): boolean {
  const visible = filterMenus(appMenus, permissions, reserved)
  const leaves = visible.flatMap((item) => (item.children ? item.children : [item]))
  return leaves.some((item) => item.path === path)
}
