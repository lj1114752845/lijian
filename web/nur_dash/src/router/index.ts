import { createRouter, createWebHistory } from 'vue-router'
import { hasDashView } from '../api/dashPerm'
import { ensureHydrated } from '../api/http'
import { clearSession, hasSession } from '../api/sessionStore'

const router = createRouter({
  // history：URL 无 #；生产 base=/nurdash/，Nginx 需对本目录做 SPA try_files
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('../views/LoginView.vue'),
      meta: { public: true },
    },
    {
      path: '/',
      name: 'dash',
      component: () => import('../components/DashShell.vue'),
    },
    {
      path: '/:pathMatch(.*)*',
      redirect: '/',
    },
  ],
})

const PRODUCT = '护理大屏'

router.afterEach((to) => {
  document.title = to.name === 'login' ? `登录 - ${PRODUCT}` : PRODUCT
})

router.beforeEach(async (to) => {
  if (to.meta.public) {
    if (to.name === 'login') {
      const ok = hasSession() || (await ensureHydrated())
      if (ok && hasDashView()) {
        const redirect = typeof to.query.redirect === 'string' ? to.query.redirect : '/'
        return redirect.startsWith('/') ? redirect : '/'
      }
      if (ok && !hasDashView()) {
        clearSession()
      }
    }
    return true
  }

  const signed = hasSession() || (await ensureHydrated())
  if (!signed) {
    return {
      name: 'login',
      query: { redirect: to.fullPath === '/' ? undefined : to.fullPath },
    }
  }
  if (!hasDashView()) {
    clearSession()
    return { name: 'login', query: { reason: 'forbidden' } }
  }
  return true
})

export default router
