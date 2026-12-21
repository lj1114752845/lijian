<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NAvatar, NButton, NDropdown, NIcon, NPopover, useDialog } from 'naive-ui'
import { ColorPaletteOutline } from '@vicons/ionicons5'
import AppLogo from './AppLogo.vue'
import { injectSession } from '../composables/useSession'
import { injectSkin } from '../composables/useSkin'
import { injectViewport } from '../composables/useViewport'
import { usePublicBranding } from '../composables/usePublicBranding'

const props = defineProps<{
  collapsed: boolean
}>()

const route = useRoute()
const router = useRouter()
const dialog = useDialog()
const { session, signOut } = injectSession()
const { skinId, skins, setSkin } = injectSkin()
const { siderWidth, siderCollapsedWidth } = injectViewport()
const pageTitle = computed(() =>
  typeof route.meta.title === 'string' ? route.meta.title : '首页',
)
const { displayName: brandName, logoSrc, ensureLoaded } = usePublicBranding()

const displayName = computed(() => session.value?.user.name || '未登录')
const avatarText = computed(() => (displayName.value || '实').slice(0, 1))
const userMenus = [{ label: '退出登录', key: 'logout' }]
/** 与侧栏同宽，避免 logo 区比蓝底侧栏多出一截 */
const brandWidth = computed(() =>
  props.collapsed ? siderCollapsedWidth.value : siderWidth.value,
)

onMounted(() => {
  void ensureLoaded()
})

async function onUserCommand(key: string | number) {
  if (key !== 'logout') return
  const ok = await new Promise<boolean>((resolve) => {
    dialog.warning({
      title: '退出登录',
      content: '确定退出护理系统平台吗？',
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
        <div class="sub">系统平台</div>
      </div>
    </div>

    <div class="module">{{ pageTitle }}</div>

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
          <NAvatar round :size="28" color="#f5c84c" class="user-avatar">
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
  padding: var(--header-pad);
  margin: 0;
  font-size: var(--name-size);
  font-weight: 700;
  color: var(--color-text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.actions {
  display: flex;
  align-items: center;
  gap: var(--header-gap);
  flex-shrink: 0;
  padding-right: 16px;
}

.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  border: 0;
  background: transparent;
  color: inherit;
  cursor: pointer;
  padding: 2px 4px;
  border-radius: 8px;
}

.user-trigger:hover {
  background: rgba(var(--color-text-rgb), 0.06);
}

.user-avatar {
  color: var(--color-on-primary) !important;
  font-weight: 700;
}

.user-name {
  max-width: 7em;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.skin-panel {
  width: 220px;
}

.skin-title {
  font-size: 12px;
  color: var(--color-text-muted);
  margin-bottom: 10px;
}

.skin-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}

.skin-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-surface);
  color: var(--color-text);
  cursor: pointer;
}

.skin-item.active {
  border-color: var(--color-primary);
  box-shadow: 0 0 0 1px var(--color-primary);
}

.swatch {
  width: 14px;
  height: 14px;
  border-radius: 50%;
  flex-shrink: 0;
}
</style>
