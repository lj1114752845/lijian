<script setup lang="ts">
import { computed, provide, watchEffect } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  NConfigProvider,
  NDialogProvider,
  NMessageProvider,
  NNotificationProvider,
  darkTheme,
  dateZhCN,
  zhCN,
} from 'naive-ui'
import { useSession, sessionKey } from './composables/useSession'
import { useSkin, skinKey } from './composables/useSkin'
import { useViewport, viewportKey } from './composables/useViewport'
import { createThemeOverrides } from './theme'
import { setSessionExpiredHandler } from './api/sessionStore'

const route = useRoute()
const router = useRouter()
const viewport = useViewport()
const skinState = useSkin()
const sessionState = useSession()
provide(viewportKey, viewport)
provide(skinKey, skinState)
provide(sessionKey, sessionState)

setSessionExpiredHandler(({ remote }) => {
  goLoginAfterSessionGone(remote ? 'logout' : 'expired', remote)
})

/** 会话没了：其它 tab 先尝试关闭（仅脚本打开的窗口有效），关不掉再进登录页 */
function goLoginAfterSessionGone(reason: string, preferClose: boolean) {
  sessionState.session.value = null
  if (preferClose) {
    window.close()
    window.setTimeout(() => {
      if (route.name !== 'login') {
        void router.replace({ name: 'login', query: { reason } })
      }
    }, 150)
    return
  }
  if (route.name !== 'login') {
    void router.replace({ name: 'login', query: { reason } })
  }
}

const isLogin = computed(() => route.name === 'login')
const themeOverrides = computed(() =>
  createThemeOverrides(viewport.density.value, skinState.skin.value),
)
const naiveTheme = computed(() => {
  if (isLogin.value) return null
  return skinState.skin.value.mode === 'dark' ? darkTheme : null
})

watchEffect(() => {
  document.documentElement.dataset.density = viewport.density.value
})
</script>

<template>
  <NConfigProvider
    :locale="zhCN"
    :date-locale="dateZhCN"
    :theme="naiveTheme"
    :theme-overrides="themeOverrides"
  >
    <NMessageProvider>
      <NNotificationProvider placement="top-right" :max="3">
        <NDialogProvider>
          <router-view />
        </NDialogProvider>
      </NNotificationProvider>
    </NMessageProvider>
  </NConfigProvider>
</template>
