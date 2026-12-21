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
import { useDashStore } from './composables/useDashStore'
import { sessionKey, useSession } from './composables/useSession'
import { applyDashSkin, createDashThemeOverrides, skinOf } from './skins'

const route = useRoute()
const router = useRouter()
const store = useDashStore()
const sessionState = useSession()
provide(sessionKey, sessionState)

setSessionExpiredHandler(({ remote }) => {
  sessionState.session.value = null
  if (route.name !== 'login') {
    void router.replace({ name: 'login', query: { reason: remote ? 'logout' : 'expired' } })
  }
})

const isLogin = computed(() => route.name === 'login')
const skin = computed(() => skinOf(store.app.value.common.theme))

watchEffect(() => {
  if (!isLogin.value) applyDashSkin(skin.value)
})

const naiveTheme = computed(() => {
  if (isLogin.value) return null
  return skin.value.mode === 'dark' ? darkTheme : null
})
const themeOverrides = computed(() => {
  if (isLogin.value) {
    return {
      common: {
        primaryColor: '#18a8e8',
        primaryColorHover: '#3bb8ee',
        primaryColorPressed: '#128fc9',
        borderRadius: '6px',
      },
    }
  }
  return createDashThemeOverrides(skin.value)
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
