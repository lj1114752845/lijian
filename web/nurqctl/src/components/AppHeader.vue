<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  NAvatar,
  NButton,
  NDropdown,
  NIcon,
  NPopover,
  useDialog,
} from 'naive-ui'
import { ColorPaletteOutline } from '@vicons/ionicons5'
import AppLogo from './AppLogo.vue'
import { injectSession } from '../composables/useSession'
import { injectSkin } from '../composables/useSkin'
import { injectViewport } from '../composables/useViewport'
import { usePublicBranding } from '../composables/usePublicBranding'
import { avatarSrc as toAvatarSrc } from '../utils/avatar'

const props = defineProps<{
  collapsed: boolean
}>()

const route = useRoute()
const router = useRouter()
const dialog = useDialog()
const { session, signOut, avatarNonce } = injectSession()
const { skinId, skins, setSkin } = injectSkin()
const { siderWidth, siderCollapsedWidth } = injectViewport()
const pageTitle = computed(() =>
  typeof route.meta.title === 'string' ? route.meta.title : '首页',
)
const { displayName: brandName, logoSrc, ensureLoaded } = usePublicBranding()

const displayName = computed(() => session.value?.user.name || '未登录')
const avatarSrc = computed(() => toAvatarSrc(session.value?.user.avatar, avatarNonce.value))
const avatarText = computed(() => (displayName.value || '质').slice(0, 1))
const userMenus = computed(() => {
  const items: { label: string; key: string }[] = [{ label: '个人资料', key: 'profile' }]
  if (!session.value?.user?.reserved) {
    items.push({ label: '修改密码', key: 'changePassword' })
  }
  items.push({ label: '退出登录', key: 'logout' })
  return items
})
/** 与侧栏同宽，避免 logo 区比蓝底侧栏多出一截 */
const brandWidth = computed(() =>
  props.collapsed ? siderCollapsedWidth.value : siderWidth.value,
)

onMounted(() => {
  void ensureLoaded()
})

async function onUserCommand(key: string | number) {
  if (key === 'profile') {
    await router.push({ name: 'profile' })
    return
  }
  if (key === 'changePassword') {
    await router.push({ name: 'changePassword' })
    return
  }
  if (key !== 'logout') return
  const ok = await new Promise<boolean>((resolve) => {
    dialog.warning({
      title: '退出登录',
      content: '确定退出护理质控吗？',
      positiveText: '退出',
      negativeText: '取消',
      onPositiveClick: () => resolve(true),
      onNegativeClick: () => resolve(false),
      onClose: () => resolve(false),
    })
  })
  if (!ok) return
  await signOut()
  await router.replace({ name: 'login', query: { reason: 'logout' } })
}
</script>

<template>
  <header class="header">
    <div class="brand" :class="{ collapsed: props.collapsed }" :style="{ width: `${brandWidth}px` }">
      <AppLogo :src="logoSrc" />
      <div v-show="!props.collapsed" class="brand-text">
        <div class="name">{{ brandName }}</div>
        <div class="sub">护理质控</div>
      </div>
    </div>

    <div class="module">
      <span class="module-title">{{ pageTitle }}</span>
      <div id="qc-header-toolbar" class="module-toolbar" />
    </div>

    <div class="actions">
      <NPopover trigger="click" placement="bottom-end">
        <template #trigger>
          <NButton text size="medium">
            <template #icon>
              <NIcon :component="ColorPaletteOutline" />
            </template>
            换肤
          </NButton>
        </template>
        <div class="skin-panel">
          <div class="skin-title">选择皮肤</div>
          <div class="skin-grid">
            <button
              v-for="item in skins"
              :key="item.id"
              type="button"
              class="skin-item"
              :class="{ active: item.id === skinId }"
              @click="setSkin(item.id)"
            >
              <i class="swatch" :style="{ background: item.swatch }" />
              <span>{{ item.name }}</span>
            </button>
          </div>
        </div>
      </NPopover>

      <NDropdown :options="userMenus" trigger="click" @select="onUserCommand">
        <button type="button" class="user-trigger">
          <NAvatar
            v-if="avatarSrc"
            :key="`img-${avatarNonce}`"
            round
            :size="28"
            :src="avatarSrc"
            class="user-avatar"
          />
          <NAvatar
            v-else
            :key="`text-${avatarNonce}`"
            round
            :size="28"
            color="#f5c84c"
            class="user-avatar"
          >
            {{ avatarText }}
          </NAvatar>
          <span class="user-name">{{ displayName }}</span>
        </button>
      </NDropdown>
    </div>
  </header>
</template>

<style scoped>
.header {
  height: var(--header-h);
  display: flex;
  align-items: stretch;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
  padding: 0 14px;
  box-sizing: border-box;
  border-right: 1px solid var(--color-border);
}

.brand.collapsed {
  justify-content: center;
  padding: 0;
}

.brand-text {
  min-width: 0;
  line-height: 1.15;
}

.name {
  font-size: var(--logo-size);
  font-weight: 800;
  color: var(--brand);
  letter-spacing: 0.02em;
  white-space: nowrap;
}

.sub {
  font-size: 12px;
  color: var(--color-text-muted);
  font-weight: 600;
  margin-top: 2px;
}

.module {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: var(--header-pad);
  margin: 0;
  overflow: hidden;
}

.module-title {
  flex-shrink: 0;
  font-size: var(--name-size);
  font-weight: 700;
  color: var(--color-text);
  white-space: nowrap;
}

.module-toolbar {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  overflow: hidden;
}

.actions {
  display: flex;
  align-items: center;
  gap: var(--header-gap);
  flex-shrink: 0;
  padding-right: 16px;
}

.skin-panel {
  width: 220px;
  padding: 4px;
}

.skin-title {
  font-size: 12px;
  font-weight: 700;
  color: var(--color-text-muted);
  margin-bottom: 8px;
}

.skin-grid {
  display: grid;
  gap: 6px;
}

.skin-item {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 8px 10px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  cursor: pointer;
  font-size: 13px;
  color: var(--color-text);
}

.skin-item:hover {
  background: rgba(var(--color-primary-rgb), 0.08);
}

.skin-item.active {
  border-color: var(--color-primary);
  background: rgba(var(--color-primary-rgb), 0.12);
}

.swatch {
  width: 14px;
  height: 14px;
  border-radius: 50%;
  flex-shrink: 0;
}

.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 4px 6px;
  border: none;
  border-radius: 999px;
  background: transparent;
  cursor: pointer;
  color: var(--color-text);
}

.user-trigger:hover {
  background: rgba(var(--color-primary-rgb), 0.08);
}

.user-avatar {
  color: #1a1a1a !important;
  font-weight: 800;
}

.user-name {
  font-size: 13px;
  font-weight: 700;
  max-width: 96px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
