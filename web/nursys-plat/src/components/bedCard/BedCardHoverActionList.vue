<script setup lang="ts">
import { NButton, NCheckbox, NIcon, NScrollbar, NSpace } from 'naive-ui'
import { ChevronDownOutline, ChevronUpOutline } from '@vicons/ionicons5'

export type HoverActionRow = {
  key: string
  label: string
  color: string
  enabled: boolean
}

defineProps<{
  rows: HoverActionRow[]
  hoverActions: string[]
}>()

const emit = defineEmits<{
  toggle: [key: string, checked: boolean]
  move: [key: string, dir: -1 | 1]
}>()
</script>

<template>
  <div class="hover-block">
    <div class="pane-title">悬浮菜单功能</div>
    <p class="hint">勾选显示；上下调整顺序。位置与样式固定，仅配置功能。</p>
    <NScrollbar class="hover-scroll">
      <div class="hover-list">
        <div v-for="item in rows" :key="item.key" class="hover-row">
          <NCheckbox
            :checked="item.enabled"
            @update:checked="(v) => emit('toggle', item.key, v)"
          >
            <span class="hover-label" :style="{ color: item.color }">{{ item.label }}</span>
            <span class="hover-key">{{ item.key }}</span>
          </NCheckbox>
          <NSpace v-if="item.enabled" :size="4">
            <NButton
              size="tiny"
              quaternary
              :disabled="(hoverActions.indexOf(item.key) ?? -1) <= 0"
              @click="emit('move', item.key, -1)"
            >
              <template #icon>
                <NIcon :component="ChevronUpOutline" />
              </template>
            </NButton>
            <NButton
              size="tiny"
              quaternary
              :disabled="
                (hoverActions.indexOf(item.key) ?? -1) >= hoverActions.length - 1
              "
              @click="emit('move', item.key, 1)"
            >
              <template #icon>
                <NIcon :component="ChevronDownOutline" />
              </template>
            </NButton>
          </NSpace>
        </div>
      </div>
    </NScrollbar>
  </div>
</template>

<style scoped>
.hover-block {
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.pane-title {
  font-weight: 700;
  margin-bottom: 10px;
  flex-shrink: 0;
}

.hint {
  margin: 0 0 10px;
  font-size: 13px;
  color: var(--color-text-secondary);
  line-height: 1.45;
  flex-shrink: 0;
}

.hover-scroll {
  flex: 0 1 180px;
  min-height: 0;
  max-height: 200px;
}

.hover-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-right: 4px;
}

.hover-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 8px;
  border-radius: 8px;
  background: rgba(var(--color-text-rgb), 0.04);
}

.hover-label {
  font-weight: 700;
  margin-right: 8px;
}

.hover-key {
  font-size: 12px;
  color: var(--color-text-muted);
}
</style>
