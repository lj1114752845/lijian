<script setup lang="ts">
import { computed, h } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NButton, NIcon, NMenu, NScrollbar } from 'naive-ui'
import type { MenuOption } from 'naive-ui'
import { ChevronBackOutline, ChevronForwardOutline } from '@vicons/ionicons5'
import { injectViewport } from '../composables/useViewport'
import { injectSession } from '../composables/useSession'
import { appMenus, filterMenus } from '../data/menus'
import type { AppMenu } from '../data/menus'
import { menuIconOf } from '../data/menuIcons'

const props = defineProps<{
  collapsed: boolean
}>()

const emit = defineEmits<{
  toggle: []
}>()

const route = useRoute()
const router = useRouter()
const { siderCollapsedWidth, iconSize } = injectViewport()
const { session } = injectSession()
const userName = computed(() => session.value?.user.name || '未登录')

function toOption(item: AppMenu): MenuOption {
  return {
    key: item.path,
    label: item.title,
    icon: () => h(NIcon, { size: iconSize.value }, { default: () => h(menuIconOf(item.icon)) }),
    children: item.children?.map(toOption),
  }
}

const options = computed<MenuOption[]>(() => {
  const user = session.value?.user
  return filterMenus(appMenus, user?.permissions, user?.reserved).map(toOption)
})

/** 详情子路由仍高亮对应一级菜单 */
const activeKey = computed(() => {
  const path = route.path
  if (path.startsWith('/adverse')) return '/adverse'
  if (path.startsWith('/check')) return '/check'
  return path
})

const defaultExpanded = computed(() => {
  if (route.path.startsWith('/maintain')) return ['/maintain']
  return []
})

function handleSelect(key: string) {
  void router.push(key)
}
</script>

<template>
  <div class="sidebar">
    <div class="user" :class="{ collapsed: props.collapsed }">
      <div v-show="!props.collapsed" class="user-text">
        <div class="hello">您好, {{ userName }}</div>
        <div class="welcome">欢迎回来</div>
      </div>
    </div>

    <div class="menu-scroll">
      <NScrollbar>
        <NMenu
          :value="activeKey"
          :collapsed="props.collapsed"
          :collapsed-width="siderCollapsedWidth"
          :options="options"
          :default-expanded-keys="defaultExpanded"
          :root-indent="18"
          :indent="16"
          @update:value="handleSelect"
        />
      </NScrollbar>
    </div>

    <div class="collapse">
      <NButton text class="collapse-btn" @click="emit('toggle')">
        <template #icon>
          <NIcon :component="props.collapsed ? ChevronForwardOutline : ChevronBackOutline" />
        </template>
        <span v-show="!props.collapsed">收起</span>
      </NButton>
    </div>
  </div>
</template>

<style scoped>
.sidebar {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  color: var(--sider-text);
}

.user {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: var(--user-pad);
}

.menu-scroll {
  flex: 1 1 auto;
  min-height: 0;
  overflow: hidden;
}

.user.collapsed {
  display: none;
}

.hello {
  font-size: var(--meta-size);
  font-weight: 700;
  white-space: nowrap;
}

.welcome {
  font-size: calc(var(--meta-size) - 1px);
  opacity: 0.92;
  margin-top: 2px;
}

/*
 * 展开 / 收起选中样式统一（与主题 itemColorActive 白底+主色一致）。
 * 收起时 Naive 有时只改图标色、底不稳，这里对齐展开态。
 * 父级 child-active：只提示「本组有选中」，颜色比叶子选中淡一档。
 */
.sidebar :deep(.n-menu-item-content--selected) {
  border-radius: var(--n-border-radius);
  color: var(--color-primary) !important;
}

.sidebar :deep(.n-menu-item-content--selected::before) {
  background-color: var(--color-on-primary) !important;
}

.sidebar :deep(.n-menu-item-content--selected .n-menu-item-content-header),
.sidebar :deep(.n-menu-item-content--selected .n-icon),
.sidebar :deep(.n-menu-item-content--selected .n-base-icon) {
  color: var(--color-primary) !important;
}

.sidebar :deep(.n-menu-item-content--child-active:not(.n-menu-item-content--selected)) {
  border-radius: var(--n-border-radius);
  color: var(--sider-text) !important;
}

.sidebar :deep(.n-menu-item-content--child-active:not(.n-menu-item-content--selected)::before) {
  background-color: rgba(255, 255, 255, 0.28) !important;
}

.sidebar :deep(.n-menu-item-content--child-active:not(.n-menu-item-content--selected) .n-menu-item-content-header),
.sidebar :deep(.n-menu-item-content--child-active:not(.n-menu-item-content--selected) .n-icon),
.sidebar :deep(.n-menu-item-content--child-active:not(.n-menu-item-content--selected) .n-base-icon) {
  color: var(--sider-text) !important;
}

.collapse {
  flex-shrink: 0;
  box-sizing: border-box;
  height: var(--footer-h);
  display: flex;
  align-items: center;
  border-top: 1px solid rgba(var(--sider-text-rgb), 0.18);
  padding: 0 10px;
}

.collapse-btn {
  color: var(--sider-text) !important;
  width: 100%;
  justify-content: flex-start;
  height: 100%;
}
</style>
