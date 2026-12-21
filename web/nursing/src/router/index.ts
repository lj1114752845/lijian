import { createRouter, createWebHistory } from 'vue-router'
import { appMenus, firstAllowedPath, hasAnyPermission, hasPermission } from '../data/menus'
import { getSession, hasSession } from '../api/sessionStore'
import { ensureHydrated } from '../api/http'
import type { AppMenu } from '../data/menus'

/** 展开菜单树：只保留叶子节点（父菜单仅作分组，不生成路由） */
function flattenMenus(menus: AppMenu[]): AppMenu[] {
  return menus.flatMap((item) => (item.children ? flattenMenus(item.children) : [item]))
}

/** 已实现页面的菜单名 → 组件 */
const viewComponents: Record<string, () => Promise<unknown>> = {
  handoverShiftTpl: () => import('../views/HandShiftTplManage.vue'),
  medTeamMaintain: () => import('../views/MedTeamManage.vue'),
  userMaintain: () => import('../views/UserManage.vue'),
  wristbandPrint: () => import('../views/WristbandPrintView.vue'),
  bedCardPrint: () => import('../views/BedCardPrintView.vue'),
  handover: () => import('../views/HandoverView.vue'),
  wardTasks: () => import('../views/WardTasksView.vue'),
  wardBedside: () => import('../views/WardBedsideView.vue'),
  wardTransfusion: () => import('../views/TransfusionView.vue'),
  wardOrders: () => import('../views/WardOrdersView.vue'),
  wardVitals: () => import('../views/WardVitalsView.vue'),
  wardRecords: () => import('../views/WardRecordsView.vue'),
  wardReports: () => import('../views/WardReportsView.vue'),
  noticeCenter: () => import('../views/NoticeCenterView.vue'),
  adverseReports: () => import('../views/AdverseReportsView.vue'),
  qcTasks: () => import('../views/QcTasksView.vue'),
  myCheckIssues: () => import('../views/MyCheckIssuesView.vue'),
  myRiskMeasures: () => import('../views/MyRiskMeasuresView.vue'),
  myKpiAlerts: () => import('../views/MyKpiAlertsView.vue'),
  eduResourceMaintain: () => import('../views/EduResourceManage.vue'),
}

const router = createRouter({
  // history：URL 无 #；生产 base=/nursing/，Nginx 需对本目录做 SPA try_files
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('../views/LoginView.vue'),
      meta: { public: true, title: '登录' },
    },
    {
      path: '/clinical',
      component: () => import('../layouts/ClinicalLayout.vue'),
      children: [
        {
          path: 'assess',
          name: 'clinicalAssess',
          component: () => import('../views/BedSheetAssessView.vue'),
          meta: { title: '评估', permission: 'clinical:assess' },
        },
        {
          path: 'records',
          name: 'clinicalRecords',
          component: () => import('../views/BedSheetRecordView.vue'),
          meta: { title: '护理记录', permission: 'clinical:records' },
        },
        {
          path: 'tasks',
          name: 'clinicalTasks',
          component: () => import('../views/ClinicalTasksView.vue'),
          meta: { title: '护理任务', permission: 'clinical:tasks' },
        },
        {
          path: 'bedside',
          name: 'clinicalBedside',
          component: () => import('../views/ClinicalBedsideView.vue'),
          meta: { title: '床旁执行', permission: 'clinical:bedside' },
        },
        {
          path: 'orders',
          name: 'clinicalOrders',
          component: () => import('../views/PatientOrdersView.vue'),
          meta: { title: '医嘱', permission: 'clinical:orders' },
        },
        {
          path: 'allergies',
          name: 'clinicalAllergies',
          component: () => import('../views/AllergySkinView.vue'),
          meta: { title: '过敏史', permission: 'clinical:allergy' },
        },
        {
          path: 'reports',
          name: 'clinicalReports',
          component: () => import('../views/LabExamView.vue'),
          meta: { title: '检查检验', permission: 'clinical:reports' },
        },
        {
          path: 'vitals',
          name: 'clinicalVitals',
          component: () => import('../views/VitalsView.vue'),
          meta: { title: '体温单', permission: 'clinical:vitals' },
        },
      ],
    },
    {
      path: '/',
      component: () => import('../layouts/MainLayout.vue'),
      children: [
        {
          path: 'no-access',
          name: 'noAccess',
          component: () => import('../views/Placeholder.vue'),
          meta: { title: '暂无可用功能' },
        },
        {
          path: 'beds',
          name: 'beds',
          component: () => import('../views/BedBoard.vue'),
          meta: { title: '床位卡', permission: 'beds:view' },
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
        ...flattenMenus(appMenus)
          .filter((item) => item.name !== 'beds')
          .map((item) => {
            const loader = viewComponents[item.name]
            if (!loader) {
              throw new Error(`菜单「${item.name}」未在 viewComponents 注册组件`)
            }
            return {
              path: item.path.replace(/^\//, ''),
              name: item.name,
              component: loader,
              meta: {
                title: item.title,
                permission: item.permission,
                permissions: item.permissions,
              },
            }
          }),
      ],
    },
    { path: '/med', redirect: { path: '/bedside', query: { type: 'med' } } },
    { path: '/infusion', redirect: { path: '/bedside', query: { type: 'infusion' } } },
    { path: '/skin', redirect: { path: '/bedside', query: { type: 'skin' } } },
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
  const needAny = Array.isArray(to.meta.permissions) ? (to.meta.permissions as string[]) : undefined
  const need = typeof to.meta.permission === 'string' ? to.meta.permission : undefined
  if (signedIn && needAny?.length) {
    if (!hasAnyPermission(permissions, needAny, reserved)) {
      return { path: firstAllowedPath(permissions, reserved) }
    }
  } else if (signedIn && need && !hasPermission(permissions, need, reserved)) {
    return { path: firstAllowedPath(permissions, reserved) }
  }
  return true
})

const PRODUCT = '立健护理系统'

router.afterEach((to) => {
  // 病人操作页标签由 ClinicalLayout 维护（含病人姓名），避免 afterEach 冲掉姓名
  if (to.path.startsWith('/clinical')) return
  const title = typeof to.meta.title === 'string' ? to.meta.title : ''
  document.title = title ? `${title} - ${PRODUCT}` : PRODUCT
})

export default router
