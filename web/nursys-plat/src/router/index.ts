import { createRouter, createWebHistory } from 'vue-router'
import { appMenus, firstAllowedPath, hasPermission } from '../data/menus'
import { getSession, hasSession } from '../api/sessionStore'
import { ensureHydrated } from '../api/http'
import type { AppMenu } from '../data/menus'

function flattenMenus(menus: AppMenu[]): AppMenu[] {
  return menus.flatMap((item) => (item.children ? flattenMenus(item.children) : [item]))
}

const viewComponents: Record<string, () => Promise<unknown>> = {
  bedCardLayout: () => import('../views/BedCardLayoutManage.vue'),
  tempSheetLayout: () => import('../views/TempSheetLayoutManage.vue'),
  vitalDayLayout: () => import('../views/VitalDayItemManage.vue'),
  vitalSignLayout: () => import('../views/VitalSignItemManage.vue'),
  labelWristLayout: () => import('../views/LabelWristLayoutManage.vue'),
  labelBedCardLayout: () => import('../views/LabelBedCardLayoutManage.vue'),
  eventMaintain: () => import('../views/CareRuleManage.vue'),
  careTplMaintain: () => import('../views/CareTplManage.vue'),
  handPatientModelMaintain: () => import('../views/HandPatientModelManage.vue'),
  sheetMaintain: () => import('../views/SheetManage.vue'),
  bedsideFlowMaintain: () => import('../views/BedsideFlowStepManage.vue'),
  bloodFlowMaintain: () => import('../views/BloodFlowConfigManage.vue'),
  deptMaintain: () => import('../views/DeptManage.vue'),
  sysConfigMaintain: () => import('../views/SysConfigManage.vue'),
  metaMaintain: () => import('../views/MetaManage.vue'),
  kpiIndicatorMaintain: () => import('../views/KpiIndicatorManage.vue'),
  appReleaseMaintain: () => import('../views/AppReleaseManage.vue'),
  userMaintain: () => import('../views/UserManage.vue'),
  roleMaintain: () => import('../views/RoleManage.vue'),
  permissionMaintain: () => import('../views/PermissionManage.vue'),
  loginLogMaintain: () => import('../views/LoginLogManage.vue'),
}

const router = createRouter({
  // history：URL 无 #；生产 base=/nursys-plat/，Nginx 需对本目录做 SPA try_files
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('../views/LoginView.vue'),
      meta: { public: true, title: '登录' },
    },
    {
      path: '/',
      component: () => import('../layouts/MainLayout.vue'),
      meta: { permission: 'plat:access' },
      children: [
        {
          path: 'no-access',
          name: 'noAccess',
          component: () => import('../views/Placeholder.vue'),
          meta: { title: '暂无可用功能' },
        },
        {
          path: 'profile',
          name: 'profile',
          component: () => import('../views/ProfileView.vue'),
          meta: { title: '个人资料' },
        },
        {
          path: 'change-password',
          name: 'changePassword',
          component: () => import('../views/ChangePasswordView.vue'),
          meta: { title: '修改密码' },
        },
        ...flattenMenus(appMenus).map((item) => ({
          path: item.path.replace(/^\//, ''),
          name: item.name,
          component: viewComponents[item.name] ?? (() => import('../views/Placeholder.vue')),
          meta: { title: item.title, permission: item.permission },
        })),
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})

router.beforeEach(async (to) => {
  await ensureHydrated()
  const signedIn = hasSession()
  if (!to.meta.public && !signedIn) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  const user = getSession()?.user
  const permissions = user?.permissions
  const reserved = user?.reserved
  if (to.name === 'login' && signedIn) {
    return { path: firstAllowedPath(permissions, reserved) }
  }
  if (signedIn && to.name === 'changePassword' && reserved) {
    return { name: 'profile' }
  }
  if (signedIn && to.path === '/') {
    return { path: firstAllowedPath(permissions, reserved) }
  }
  const need = typeof to.meta.permission === 'string' ? to.meta.permission : undefined
  if (signedIn && need && !hasPermission(permissions, need, reserved)) {
    return { path: firstAllowedPath(permissions, reserved) }
  }
  return true
})

const PRODUCT = '立健护理系统平台'

router.afterEach((to) => {
  const title = typeof to.meta.title === 'string' ? to.meta.title : ''
  document.title = title ? `${title} - ${PRODUCT}` : PRODUCT
})

export default router
