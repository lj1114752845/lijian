<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NButton, NIcon, NPopover } from 'naive-ui'
import { ColorPaletteOutline, HomeOutline, RefreshOutline } from '@vicons/ionicons5'
import AppLogo from './AppLogo.vue'
import HeaderNoticeBell from './HeaderNoticeBell.vue'
import ScopeSwitcher from './header/ScopeSwitcher.vue'
import UserMenu from './header/UserMenu.vue'
import BedBoardToolbar from './toolbars/BedBoardToolbar.vue'
import ClinicalPatientToolbar from './toolbars/ClinicalPatientToolbar.vue'
import ModuleToolbar from './toolbars/ModuleToolbar.vue'
import { injectSkin } from '../composables/useSkin'
import { injectViewport } from '../composables/useViewport'
import { usePublicBranding } from '../composables/usePublicBranding'
import type { UserScopeOption } from '../api/types'

const props = defineProps<{
  collapsed: boolean
}>()

const emit = defineEmits<{
  refresh: []
  scopeChanged: [scope: UserScopeOption]
}>()

const route = useRoute()
const router = useRouter()
const { controlSize, siderWidth, siderCollapsedWidth } = injectViewport()
const { skinId, skins, setSkin } = injectSkin()
const { displayName: brandName, logoSrc, ensureLoaded } = usePublicBranding()

const brandWidth = computed(() =>
  props.collapsed ? siderCollapsedWidth.value : siderWidth.value,
)

const isBedBoard = computed(() => route.name === 'beds')
const isClinical = computed(() => route.path.startsWith('/clinical'))

function goHome() {
  void router.push({ name: 'beds' })
}

onMounted(() => {
  void ensureLoaded()
})
</script>

<template>
  <header class="header">
    <div class="brand" :class="{ collapsed: props.collapsed }" :style="{ width: `${brandWidth}px` }">
      <AppLogo :src="logoSrc" />
      <div v-show="!props.collapsed" class="brand-text">
        <div class="name">{{ brandName }}</div>
      </div>
    </div>

    <div class="module">
      <BedBoardToolbar v-if="isBedBoard" />
      <ClinicalPatientToolbar v-else-if="isClinical" />
      <ModuleToolbar v-else />
    </div>

    <div class="actions">
      <template v-if="!isClinical">
        <ScopeSwitcher @scope-changed="emit('scopeChanged', $event)" />

        <NPopover trigger="click" placement="bottom-end">
          <template #trigger>
            <NButton text :size="controlSize">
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

        <NButton text :size="controlSize" @click="emit('refresh')">
          <template #icon>
            <NIcon :component="RefreshOutline" />
          </template>
          刷新
        </NButton>
      </template>

      <NButton
        v-if="isClinical"
        text
        circle
        :size="controlSize"
        title="返回床位卡"
        aria-label="返回床位卡"
        @click="goHome"
      >
        <template #icon>
          <NIcon :component="HomeOutline" />
        </template>
      </NButton>

      <HeaderNoticeBell />
      <UserMenu />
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
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

.module {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  padding: var(--header-pad);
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
