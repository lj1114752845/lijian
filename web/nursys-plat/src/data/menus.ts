export interface AppMenu {
  path: string
  name: string
  title: string
  icon: string
  /** 平台统一认 plat:access */
  permission?: string
  children?: AppMenu[]
}

const PLAT = 'plat:access'

export const appMenus: AppMenu[] = [
  {
    path: '/layout',
    name: 'layout',
    title: '布局维护',
    icon: 'layout',
    children: [
      {
        path: '/layout/bed-card',
        name: 'bedCardLayout',
        title: '床位卡布局',
        icon: 'bed',
        permission: PLAT,
      },
      {
        path: '/layout/temp-sheet',
        name: 'tempSheetLayout',
        title: '体温单布局',
        icon: 'temp',
        permission: PLAT,
      },
      {
        path: '/layout/vital-day',
        name: 'vitalDayLayout',
        title: '体温单日项目',
        icon: 'temp',
        permission: PLAT,
      },
      {
        path: '/layout/vital-sign',
        name: 'vitalSignLayout',
        title: '体温单体征项',
        icon: 'temp',
        permission: PLAT,
      },
      {
        path: '/layout/label-wrist',
        name: 'labelWristLayout',
        title: '腕带标签布局',
        icon: 'label',
        permission: PLAT,
      },
      {
        path: '/layout/label-bed-card',
        name: 'labelBedCardLayout',
        title: '床位卡标签布局',
        icon: 'label',
        permission: PLAT,
      },
    ],
  },
  {
    path: '/care',
    name: 'care',
    title: '护理计划',
    icon: 'event',
    children: [
      { path: '/care/rules', name: 'eventMaintain', title: '计划规则', icon: 'event', permission: PLAT },
      { path: '/care/tpls', name: 'careTplMaintain', title: '计划模板', icon: 'form', permission: PLAT },
    ],
  },
  {
    path: '/handover',
    name: 'handover',
    title: '交班配置',
    icon: 'handover',
    children: [
      {
        path: '/handover/patient-models',
        name: 'handPatientModelMaintain',
        title: '病人填写模型',
        icon: 'handover',
        permission: PLAT,
      },
    ],
  },
  {
    path: '/maintain',
    name: 'maintain',
    title: '数据维护',
    icon: 'maintain',
    children: [
      { path: '/maintain/sheets', name: 'sheetMaintain', title: '文书维护', icon: 'form', permission: PLAT },
      {
        path: '/maintain/bedside-flow',
        name: 'bedsideFlowMaintain',
        title: '床旁流程',
        icon: 'bedside',
        permission: PLAT,
      },
      {
        path: '/maintain/blood-flow',
        name: 'bloodFlowMaintain',
        title: '输血流程',
        icon: 'list',
        permission: PLAT,
      },
      { path: '/maintain/depts', name: 'deptMaintain', title: '科室维护', icon: 'dept', permission: PLAT },
      {
        path: '/maintain/sys-config',
        name: 'sysConfigMaintain',
        title: '系统配置',
        icon: 'settings',
        permission: PLAT,
      },
      { path: '/maintain/metadata', name: 'metaMaintain', title: '元数据维护', icon: 'meta', permission: PLAT },
      {
        path: '/maintain/kpi-indicators',
        name: 'kpiIndicatorMaintain',
        title: '质量指标公式',
        icon: 'stats',
        permission: PLAT,
      },
      {
        path: '/maintain/app-releases',
        name: 'appReleaseMaintain',
        title: '移动端版本',
        icon: 'phone',
        permission: PLAT,
      },
      { path: '/maintain/users', name: 'userMaintain', title: '平台账号', icon: 'user', permission: PLAT },
      { path: '/maintain/roles', name: 'roleMaintain', title: '角色维护', icon: 'role', permission: PLAT },
      {
        path: '/maintain/permissions',
        name: 'permissionMaintain',
        title: '权限维护',
        icon: 'perm',
        permission: PLAT,
      },
      {
        path: '/maintain/login-logs',
        name: 'loginLogMaintain',
        title: '登录记录',
        icon: 'clipboard',
        permission: PLAT,
      },
    ],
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
