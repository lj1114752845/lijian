<script setup lang="ts">
import { watch } from 'vue'
import { NButton, NSpin, useMessage } from 'naive-ui'
import QcCheckCompleteModal from '../components/QcCheckCompleteModal.vue'
import QcAdverseCompleteModal from '../components/QcAdverseCompleteModal.vue'
import QcTaskBlockList from '../components/QcTaskBlockList.vue'
import NurseLoading from '../components/NurseLoading.vue'
import { useQcTasks } from '../composables/useQcTasks'

const message = useMessage()
const {
  loading,
  feedback,
  completingKey,
  kindFilter,
  kindTabs,
  blocks,
  pendingCount,
  shownBlocks,
  hasMore,
  checkModalShow,
  checkModalMode,
  checkTask,
  adverseModalShow,
  adverseModalReadonly,
  adverseTask,
  setKind,
  loadMore,
  load,
  viewCheckEvidence,
  runCheck,
  runCheckSelf,
  viewAdverseEvidence,
  runAdverse,
} = useQcTasks()

// 同步消费，保证“已完成”先于随后 load 的错误提示。
watch(feedback, (item) => {
  if (item) message[item.type](item.message)
}, { flush: 'sync' })
</script>

<template>
  <div class="tasks-page">
    <div class="tasks-toolbar">
      <div class="tasks-tabs" role="tablist">
        <button
          v-for="tab in kindTabs"
          :key="tab.key"
          type="button"
          role="tab"
          class="tasks-tab"
          :class="{ active: kindFilter === tab.key }"
          :aria-selected="kindFilter === tab.key"
          @click="setKind(tab.key)"
        >
          {{ tab.label }}
          <span v-if="tab.key === 'all' && pendingCount > 0" class="tasks-tab-badge">
            {{ pendingCount > 99 ? '99+' : pendingCount }}
          </span>
        </button>
      </div>
      <div class="tasks-toolbar-right">
        <NButton size="small" :loading="loading" @click="load">刷新</NButton>
      </div>
    </div>

    <div class="tasks-body">
      <NSpin :show="loading" class="tasks-spin" :rotate="false" :size="72">
        <template #icon><NurseLoading :size="72" text="" bare /></template>
        <template #description>加载中…</template>
        <QcTaskBlockList
          :shown-blocks="shownBlocks"
          :blocks-length="blocks.length"
          :has-more="hasMore"
          :completing-key="completingKey"
          :view-check-evidence="viewCheckEvidence"
          :run-check-self="runCheckSelf"
          :run-check="runCheck"
          :view-adverse-evidence="viewAdverseEvidence"
          :run-adverse="runAdverse"
          @load-more="loadMore"
        />
      </NSpin>
    </div>

    <QcCheckCompleteModal
      v-model:show="checkModalShow"
      :task="checkTask"
      :mode="checkModalMode"
      @done="load"
    />
    <QcAdverseCompleteModal
      v-model:show="adverseModalShow"
      :task="adverseTask"
      :readonly="adverseModalReadonly"
      @done="load"
    />
  </div>
</template>

<style scoped>
.tasks-page {
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
  width: 100%;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  overflow: hidden;
  background: var(--color-surface);
}

.tasks-toolbar {
  flex-shrink: 0;
  display: flex;
  align-items: stretch;
  justify-content: space-between;
  gap: 12px;
  min-height: 48px;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-surface);
}

.tasks-tabs {
  display: flex;
  flex-shrink: 0;
}

.tasks-tab {
  position: relative;
  min-width: 72px;
  height: 48px;
  padding: 0 18px;
  border: 0;
  border-right: 1px solid var(--color-border);
  background: transparent;
  color: var(--color-text);
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.tasks-tab.active {
  background: var(--mix-color-primary-12-color-surface);
  color: var(--color-primary);
}

.tasks-tab-badge {
  position: absolute;
  top: 8px;
  right: 10px;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: 8px;
  background: var(--color-error);
  color: var(--color-on-primary);
  font-size: 12px;
  font-weight: 700;
  line-height: 16px;
  text-align: center;
}

.tasks-toolbar-right {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 0 16px;
  margin-left: auto;
  flex-wrap: wrap;
}

.tasks-body {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 0;
}

.tasks-spin {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.tasks-spin :deep(.n-spin-container),
.tasks-spin :deep(.n-spin-content) {
  flex: 1;
  min-height: 0;
  height: 100% !important;
  display: flex;
  flex-direction: column;
}
</style>
