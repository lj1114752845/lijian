<script setup lang="ts">
import { computed } from 'vue'
import { NButton, NIcon, NPopover } from 'naive-ui'
import { ColorPaletteOutline } from '@vicons/ionicons5'
import { useDashStore } from '../composables/useDashStore'
import { dashSkins, type DashSkinId } from '../skins'

const store = useDashStore()
const current = computed(() => store.app.value.common.theme)

function pick(id: DashSkinId) {
  store.updateCommon({ theme: id })
}
</script>

<template>
  <NPopover trigger="click" placement="bottom-end">
    <template #trigger>
      <NButton size="small" quaternary title="换肤">
        <template #icon>
          <NIcon :component="ColorPaletteOutline" />
        </template>
        换肤
      </NButton>
    </template>
    <div class="skin-menu">
      <div class="skin-menu__title">选择皮肤</div>
      <div class="skin-menu__grid">
        <button
          v-for="item in dashSkins"
          :key="item.id"
          type="button"
          class="skin-menu__item"
          :class="{ active: current === item.id }"
          @click="pick(item.id)"
        >
          <i class="skin-menu__swatch" :style="{ background: item.swatch }" />
          <span>{{ item.name }}</span>
        </button>
      </div>
    </div>
  </NPopover>
</template>

<style scoped>
.skin-menu {
  width: 220px;
}

.skin-menu__title {
  font-size: 12px;
  color: var(--text-muted);
  margin-bottom: 10px;
}

.skin-menu__grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}

.skin-menu__item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border: 1px solid var(--panel-border);
  border-radius: 8px;
  background: var(--panel-body-bg);
  color: var(--text-h);
  cursor: pointer;
  font-size: 13px;
}

.skin-menu__item.active {
  border-color: var(--accent);
  box-shadow: 0 0 0 1px var(--accent);
}

.skin-menu__swatch {
  width: 14px;
  height: 14px;
  border-radius: 50%;
  flex-shrink: 0;
}
</style>
