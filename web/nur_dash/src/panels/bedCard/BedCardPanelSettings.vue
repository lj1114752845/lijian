<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  NButton,
  NForm,
  NFormItem,
  NInputNumber,
  NSpace,
  NSwitch,
  NText,
} from 'naive-ui'
import BedCardLayoutEditor from './BedCardLayoutEditor.vue'
import { cloneLayout } from './layout/widgets'
import type { BedCardLayout } from './layout/types'
import type { BedCardPanelConfig } from './types'

const config = defineModel<BedCardPanelConfig>('config', { required: true })
const editorOpen = ref(false)

const columns = computed({
  get: () => config.value.columns,
  set: (v: number | null) => {
    config.value = { ...config.value, columns: Math.max(0, Math.min(12, Math.round(v ?? 0))) }
  },
})

const cardScale = computed({
  get: () => Math.round((config.value.cardScale || 1) * 100),
  set: (v: number | null) => {
    const pct = Math.max(50, Math.min(150, Math.round(v ?? 100)))
    config.value = { ...config.value, cardScale: pct / 100 }
  },
})

const occupiedOnly = computed({
  get: () => config.value.occupiedOnly,
  set: (v: boolean) => {
    config.value = { ...config.value, occupiedOnly: v }
  },
})

const cardLayout = computed({
  get: () => config.value.cardLayout,
  set: (v: BedCardLayout) => {
    config.value = { ...config.value, cardLayout: cloneLayout(v) }
  },
})

const layoutSummary = computed(
  () =>
    `${cardLayout.value.width}×${cardLayout.value.height} · ${cardLayout.value.widgets.length} 个组件`,
)
</script>

<template>
  <div class="bed-settings">
    <NText strong style="font-size: 13px">床位卡配置</NText>
    <NForm label-placement="top" size="small" class="bed-settings__form">
      <NFormItem label="单卡布局">
        <div class="layout-field">
          <NButton type="primary" secondary block @click="editorOpen = true">
            编辑床卡布局…
          </NButton>
          <p class="layout-field__meta" :title="layoutSummary">{{ layoutSummary }}</p>
        </div>
      </NFormItem>
      <NFormItem label="网格列数">
        <NSpace align="center" wrap>
          <NInputNumber v-model:value="columns" :min="0" :max="12" style="width: 110px" />
          <NText depth="3">0 = 自适应</NText>
        </NSpace>
      </NFormItem>
      <NFormItem label="卡片缩放">
        <NSpace align="center" wrap>
          <NInputNumber v-model:value="cardScale" :min="50" :max="150" :step="5" style="width: 110px" />
          <NText depth="3">%</NText>
        </NSpace>
      </NFormItem>
      <NFormItem label="仅显示在床">
        <NSwitch v-model:value="occupiedOnly" />
      </NFormItem>
    </NForm>

    <BedCardLayoutEditor v-model:show="editorOpen" v-model:layout="cardLayout" />
  </div>
</template>

<style scoped>
.bed-settings {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-top: 4px;
  border-top: 1px solid var(--panel-border);
  margin-top: 4px;
  min-width: 0;
}

.bed-settings__form {
  margin: 0;
  min-width: 0;
}

.bed-settings__form :deep(.n-form-item-blank) {
  display: block;
  width: 100%;
  min-width: 0;
}

.layout-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 100%;
  min-width: 0;
}

.layout-field__meta {
  margin: 0;
  font-size: 12px;
  color: var(--text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  line-height: 1.4;
}
</style>
