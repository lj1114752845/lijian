import { computed, inject, ref } from 'vue'
import type { ComputedRef, InjectionKey, Ref } from 'vue'
import { login as apiLogin, logout as apiLogout } from '../api/auth'
import { getRememberedAccount, setRememberedAccount } from '../api/rememberAccount'
import * as sessionStore from '../api/sessionStore'
import type { AuthSession, CurrentUserVo } from '../api/types'

export interface SessionState {
  session: Ref<AuthSession | null>
  rememberedAccount: Ref<string>
  isSignedIn: ComputedRef<boolean>
  signIn: (
    empNo: string,
    password: string,
    rememberCredentials: boolean,
    captchaId: string,
    captchaCode: string,
  ) => Promise<void>
  signOut: () => Promise<void>
  /** 更新本地会话中的用户资料（不换 Token） */
  patchUser: (user: CurrentUserVo) => void
  /** 头像刷新戳：用于强制 NAvatar 重挂载 */
  avatarNonce: Ref<number>
}

export const sessionKey: InjectionKey<SessionState> = Symbol('session')

export function injectSession() {
  const state = inject(sessionKey)
  if (!state) {
    throw new Error('缺少登录会话')
  }
  return state
}

let shared: SessionState | null = null

export function useSession(): SessionState {
  if (shared) return shared

  const session = ref<AuthSession | null>(sessionStore.getSession())
  const rememberedAccount = ref(getRememberedAccount() ?? '')
  const isSignedIn = computed(() => session.value !== null && !!session.value.user)
  const avatarNonce = ref(Date.now())

  sessionStore.onSessionChange(() => {
    session.value = sessionStore.getSession()
    avatarNonce.value = Date.now()
  })

  async function signIn(
    empNo: string,
    password: string,
    remember: boolean,
    captchaId: string,
    captchaCode: string,
  ) {
    sessionStore.endIntentionalLogout()
    const res = await apiLogin(empNo, password, captchaId, captchaCode)
    sessionStore.saveSession(res)
    const account = empNo.trim()
    if (remember) {
      setRememberedAccount(account)
      rememberedAccount.value = account
    } else {
      setRememberedAccount(null)
      rememberedAccount.value = ''
    }
  }

  async function signOut() {
    // 保持到路由进登录页后再 end（见 AppHeader），避免并发 401 抢写成「已过期」
    sessionStore.beginIntentionalLogout()
    try {
      await apiLogout()
    } catch {
      // 令牌已失效或网络异常：本地照常清空
    }
    sessionStore.clearSession()
    sessionStore.broadcastLogout()
  }

  function patchUser(user: CurrentUserVo) {
    const next = sessionStore.mergeSessionUser(user)
    if (!next) return
    // 新对象引用，确保顶栏/资料页响应式刷新
    session.value = { ...next, user: { ...next.user } }
    avatarNonce.value = Date.now()
  }

  shared = { session, rememberedAccount, isSignedIn, signIn, signOut, patchUser, avatarNonce }
  return shared
}
