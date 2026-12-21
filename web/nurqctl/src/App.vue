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
import { setSessionExpiredHandler } from './api/sessionStore'
import { sessionKey, useSession } from './composables/useSession'
import { skinKey, useSkin } from './composables/useSkin'
import { useViewport, viewportKey } from './composables/useViewport'
import { createThemeOverrides } from './theme'

const route = useRoute()
const router = useRouter()
const viewport = useViewport()
const sessionState = useSession()
const skinState = useSkin()
provide(viewportKey, viewport)
provide(sessionKey, sessionState)
provide(skinKey, skinState)

watchEffect(() => {
  document.documentElement.dataset.density = viewport.density.value
})

setSessionExpiredHandler(({ remote }) => {
  sessionState.session.value = null
  if (route.name !== 'login') {
    void router.replace({ name: 'login', query: { reason: remote ? 'logout' : 'expired' } })
  }
})

const isLogin = computed(() => route.name === 'login')
const themeOverrides = computed(() =>
  createThemeOverrides(viewport.density.value, skinState.skin.value),
)
const naiveTheme = computed(() => {
  if (isLogin.value) return null
  return skinState.skin.value.mode === 'dark' ? darkTheme : null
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
