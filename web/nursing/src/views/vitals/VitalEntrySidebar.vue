<script setup lang="ts">
import { NAlert, NButton, NSelect, NSwitch, NTabPane, NTabs } from 'naive-ui'
import VitalDayPanel from './VitalDayPanel.vue'
import VitalSlotPanel from './VitalSlotPanel.vue'

defineProps<{
  loading: boolean
  canPrevPage: boolean
  canNextPage: boolean
  pageIndex: number
  pageOptions: { label: string; value: number }[]
  dayOptions: { label: string; value: string; disabled?: boolean }[]
  livePreview: boolean
  selectedDate: string | null
  entryTab: 'vitals' | 'day'
  showEditLockTip: boolean
  editLockMessage: string
  saving: boolean
  canSaveSlot: boolean
  canSaveDay: boolean
  lastUpdateHint: string
}>()

const emit = defineEmits<{
  'update:livePreview': [v: boolean]
  'update:selectedDate': [v: string | null]
  'update:entryTab': [v: 'vitals' | 'day']
  goPrevPage: []
  goNextPage: []
  pageSelect: [v: number]
  clearEntry: []
  saveSlot: []
  saveDay: []
}>()
</script>

<template>
  <div class="entry ts-slot-fill">
    <header class="entry-bar">
      <div class="bar-row">
        <div class="bar-page">
          <NButton
            size="tiny"
            quaternary
            :disabled="!canPrevPage || loading"
            @click="emit('goPrevPage')"
          >
            ‹
          </NButton>
          <NSelect
            :value="pageIndex"
            :options="pageOptions"
            size="small"
            class="bar-page-select"
            :disabled="loading || !pageOptions.length"
            :consistent-menu-width="false"
            @update:value="(v: number) => emit('pageSelect', v)"
          />
          <NButton
            size="tiny"
            quaternary
            :disabled="!canNextPage || loading"
            @click="emit('goNextPage')"
          >
            ›
          </NButton>
        </div>
        <NSelect
          :value="selectedDate"
          :options="dayOptions"
          size="small"
          class="bar-day"
          placeholder="具体天"
          :disabled="!dayOptions.length"
          @update:value="(v: string | null) => emit('update:selectedDate', v)"
        />
        <label class="live-preview">
          <NSwitch
            :value="livePreview"
            size="small"
            @update:value="(v: boolean) => emit('update:livePreview', v)"
          />
          <span>预览</span>
        </label>
      </div>
    </header>

    <div class="entry-scroll">
      <NAlert
        v-if="showEditLockTip"
        class="edit-lock-alert"
        type="warning"
        :bordered="false"
        :title="editLockMessage"
      />
      <NTabs
        :value="entryTab"
        type="segment"
        size="small"
        class="entry-tabs"
        @update:value="(v: string) => emit('update:entryTab', v as 'vitals' | 'day')"
      >
        <NTabPane name="vitals" tab="体征" display-directive="show">
          <VitalSlotPanel />
        </NTabPane>
        <NTabPane name="day" tab="日项目" display-directive="show">
          <VitalDayPanel />
        </NTabPane>
      </NTabs>
    </div>

    <footer class="entry-foot">
      <div class="entry-foot-actions">
        <NButton size="small" :disabled="saving" @click="emit('clearEntry')">清空</NButton>
        <NButton
          v-if="entryTab === 'vitals'"
          type="primary"
          size="small"
          :loading="saving"
          :disabled="!canSaveSlot || saving"
          @click="emit('saveSlot')"
          >保存体征</NButton
        >
        <NButton
          v-else
          type="primary"
          size="small"
          :loading="saving"
          :disabled="!canSaveDay || saving"
          @click="emit('saveDay')"
          >保存日项目</NButton
        >
      </div>
      <div v-if="lastUpdateHint" class="entry-foot-meta">{{ lastUpdateHint }}</div>
    </footer>
  </div>
</template>

<style scoped>
.entry {
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 8px;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.edit-lock-alert {
  margin-bottom: 8px;
}
.entry-bar {
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px 12px;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-surface);
}
.bar-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.bar-page {
  flex: 1.6 1 0;
  min-width: 168px;
  display: inline-flex;
  align-items: center;
  gap: 2px;
}
.bar-page-select {
  flex: 1 1 0;
  min-width: 0;
}
.bar-page-select :deep(.n-base-selection) {
  --n-height: 28px;
}
.bar-day {
  flex: 0.9 1 0;
  min-width: 96px;
}
.live-preview {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
  font-size: 12px;
  color: var(--color-text-secondary);
  cursor: pointer;
  user-select: none;
  white-space: nowrap;
}
.entry-scroll {
  flex: 1;
  min-height: 0;
  overflow: auto;
  background: var(--color-surface);
  padding: 8px 10px;
}
.entry-tabs :deep(.n-tabs-nav) {
  margin-bottom: 8px;
}
.entry-tabs :deep(.n-tab-pane) {
  padding: 0;
}
.entry-foot {
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 12px;
  border-top: 1px solid var(--color-border);
}
.entry-foot-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
.entry-foot-meta {
  font-size: 12px;
  color: var(--color-text-secondary);
  text-align: right;
}
</style>
