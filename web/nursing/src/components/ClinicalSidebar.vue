<script setup lang="ts">
import { computed, h } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NButton, NIcon, NMenu, NScrollbar } from 'naive-ui'
import type { MenuOption } from 'naive-ui'
import { ChevronBackOutline, ChevronForwardOutline } from '@vicons/ionicons5'
import {
  HealthAllergies,
  HealthClinicalDoc,
  HealthClinicalRecord,
  HealthLab,
  HealthPda,
  HealthPrescription,
  HealthTask,
  HealthThermometer,
} from '../data/healthIcons'
import { injectViewport } from '../composables/useViewport'
import { injectSession } from '../composables/useSession'
import { hasPermission } from '../data/menus'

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

function icon(comp: unknown) {
  return () => h(NIcon, { size: iconSize.value }, { default: () => h(comp as object) })
}

/** 与病区侧栏同名同码；病人页内模块按权限过滤 */
const allOptions: Array<MenuOption & { permission: string }> = [
  { key: '/clinical/assess', label: '评估', icon: icon(HealthClinicalDoc), permission: 'clinical:assess' },
  { key: '/clinical/records', label: '护理记录', icon: icon(HealthClinicalRecord), permission: 'clinical:records' },
  { key: '/clinical/tasks', label: '护理任务', icon: icon(HealthTask), permission: 'clinical:tasks' },
  { key: '/clinical/bedside', label: '床旁执行', icon: icon(HealthPda), permission: 'clinical:bedside' },
  { key: '/clinical/vitals', label: '体温单', icon: icon(HealthThermometer), permission: 'clinical:vitals' },
  { key: '/clinical/orders', label: '医嘱', icon: icon(HealthPrescription), permission: 'clinical:orders' },
  { key: '/clinical/allergies', label: '过敏史', icon: icon(HealthAllergies), permission: 'clinical:allergy' },
  { key: '/clinical/reports', label: '检查检验', icon: icon(HealthLab), permission: 'clinical:reports' },
]

const options = computed<MenuOption[]>(() => {
  const perms = session.value?.user.permissions
  const reserved = session.value?.user.reserved
  return allOptions.filter((o) => hasPermission(perms, o.permission, reserved))
})

const activeKey = computed(() => {
  const path = route.path
  const hit = options.value.find((o) => typeof o.key === 'string' && path.startsWith(String(o.key)))
  return hit?.key ?? path
})

function handleSelect(key: string) {
  void router.push({ path: key, query: route.query })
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
