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
  patchUser: (user: CurrentUserVo) => void
}

export const sessionKey: InjectionKey<SessionState> = Symbol('session')

export function injectSession() {
  const state = inject(sessionKey)
  if (!state) throw new Error('缺少登录会话')
  return state
}

let shared: SessionState | null = null

export function useSession(): SessionState {
  if (shared) return shared

  const session = ref<AuthSession | null>(sessionStore.getSession())
  const rememberedAccount = ref(getRememberedAccount() ?? '')
  const isSignedIn = computed(() => session.value !== null && !!session.value.user)

  sessionStore.onSessionChange(() => {
    session.value = sessionStore.getSession()
  })

  async function signIn(
    empNo: string,
    password: string,
    remember: boolean,
    captchaId: string,
    captchaCode: string,
  ) {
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
    try {
      await apiLogout()
    } catch {
      // ignore
    }
    sessionStore.clearSession()
    sessionStore.broadcastLogout()
  }

  function patchUser(user: CurrentUserVo) {
    const next = sessionStore.mergeSessionUser(user)
    if (!next) return
    session.value = { ...next, user: { ...next.user } }
  }

  shared = { session, rememberedAccount, isSignedIn, signIn, signOut, patchUser }
  return shared
}
