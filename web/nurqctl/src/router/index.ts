import { createRouter, createWebHistory } from 'vue-router'
import { firstAllowedPath, hasPermission } from '../data/menus'
import { getSession, hasSession } from '../api/sessionStore'
import { ensureHydrated } from '../api/http'

const PRODUCT = '立健护理质控'

const router = createRouter({
  // history：URL 无 #；生产 base=/nurqctl/，Nginx 需对本目录做 SPA try_files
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
      children: [
        {
          path: 'no-access',
          name: 'noAccess',
          component: () => import('../views/NoAccessView.vue'),
          meta: { title: '暂无可用功能' },
        },
        {
          path: 'home',
          name: 'home',
          component: () => import('../views/HomeView.vue'),
          meta: { title: '质控看板', permission: 'qc:access' },
        },
        {
          path: 'profile',
          name: 'profile',
          component: () => import('../views/ProfileView.vue'),
          meta: { title: '个人资料', scrollMain: true },
        },
        {
          path: 'change-password',
          name: 'changePassword',
          component: () => import('../views/ChangePasswordView.vue'),
          meta: { title: '修改密码', scrollMain: true },
        },
        {
          path: 'adverse',
          name: 'adverse',
          component: () => import('../views/AdverseListView.vue'),
          meta: { title: '不良事件', permission: 'qc:adverse:view' },
        },
        {
          path: 'adverse/:id',
          name: 'adverseDetail',
          component: () => import('../views/AdverseDetailView.vue'),
          meta: { title: '事件详情', permission: 'qc:adverse:view', scrollMain: true },
        },
        {
          path: 'check',
          name: 'check',
          component: () => import('../views/CheckListView.vue'),
          meta: { title: '质控检查', permission: 'qc:check:view' },
        },
        {
          path: 'check/plans/:id',
          name: 'checkPlanDetail',
          component: () => import('../views/CheckPlanDetailView.vue'),
          meta: { title: '检查执行', permission: 'qc:check:view', scrollMain: true },
        },
        {
          path: 'check/checklists/:id',
          redirect: { name: 'check' },
        },
        {
          path: 'risk',
          name: 'risk',
          component: () => import('../views/RiskListView.vue'),
          meta: { title: '高危风险', permission: 'qc:risk:view' },
        },
        {
          path: 'risk/:id',
          name: 'riskDetail',
          component: () => import('../views/RiskDetailView.vue'),
          meta: { title: '高危个案', permission: 'qc:risk:view', scrollMain: true },
        },
        {
          path: 'kpi',
          name: 'kpi',
          component: () => import('../views/KpiView.vue'),
          meta: {
            title: '质量指标',
            permission: 'qc:kpi:view',
            // 列表页用内部 flex-height，勿 scrollMain（否则表体高度为 0）
          },
        },
        {
          path: 'notice',
          name: 'noticeSend',
          component: () => import('../views/NoticeBroadcastView.vue'),
          // 内部 flex-height 表格，勿 scrollMain（否则表体高度为 0，只剩表头）
          meta: { title: '通知管理', permission: 'notice:send-ward' },
        },
        {
          path: 'maintain/users',
          name: 'userMaintain',
          component: () => import('../views/UserManage.vue'),
          meta: { title: '质控人员', permission: 'qc:user:manage' },
        },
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
  if (signedIn && (to.path === '/' || to.path === '')) {
    return { path: firstAllowedPath(permissions, reserved) }
  }
  const need = typeof to.meta.permission === 'string' ? to.meta.permission : undefined
  if (signedIn && need && !hasPermission(permissions, need, reserved)) {
    const fallback = firstAllowedPath(permissions, reserved)
    // 避免无权限时 firstAllowed 仍指向当前页造成死循环
    if (fallback === to.path) {
      return { path: '/no-access' }
    }
    return { path: fallback }
  }
  return true
})

router.afterEach((to) => {
  const title = typeof to.meta.title === 'string' ? to.meta.title : ''
  document.title = title ? `${title} - ${PRODUCT}` : PRODUCT
})

export default router
