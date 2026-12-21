<script setup lang="ts">
import { watch } from 'vue'
import { NButton, NEmpty, NScrollbar, NSelect, NSpin, useMessage } from 'naive-ui'
import NurseTaskComboList from '../components/NurseTaskComboList.vue'
import SheetTaskDrawer from '../components/SheetTaskDrawer.vue'
import CareEvidenceCompleteModal from '../components/CareEvidenceCompleteModal.vue'
import { useClinicalTasks } from '../composables/useClinicalTasks'
import { NURSE_TASK_STATUS_TABS } from '../utils/nurseTaskStatus'
import { NURSE_TASK_TYPE_TABS } from '../utils/nurseTaskType'
import NurseLoading from '../components/NurseLoading.vue'

const message = useMessage()
const {
  clinicalPatient,
  uiNotice,
  cureNo,
  loading,
  error,
  completingId,
  filter,
  typeFilter,
  sheetDrawerShow,
  sheetTask,
  careEvidenceModalShow,
  careEvidenceMode,
  qcTask,
  pendingCount,
  visible,
  load,
  onComplete,
  openEvidenceView,
  openSheetFill,
  onSheetDone,
} = useClinicalTasks()

watch(
  () => uiNotice.notice.value,
  (n) => {
    if (n) message[n.type](n.text)
  },
)
</script>

<template>
  <div class="tasks-page">
    <div class="tasks-toolbar">
      <div class="tasks-tabs" role="tablist">
        <button
          v-for="tab in NURSE_TASK_STATUS_TABS"
          :key="tab.key"
          type="button"
          role="tab"
          class="tasks-tab"
          :class="{ active: filter === tab.key }"
          :aria-selected="filter === tab.key"
          @click="filter = tab.key"
        >
          {{ tab.label }}
          <span v-if="tab.key === 'pending' && pendingCount > 0" class="tasks-tab-badge">
            {{ pendingCount > 99 ? '99+' : pendingCount }}
          </span>
        </button>
      </div>
      <div class="tasks-toolbar-right">
        <NSelect
          v-model:value="typeFilter"
          :options="NURSE_TASK_TYPE_TABS.map((t) => ({ label: t.label, value: t.key }))"
          style="width: 128px"
          size="small"
        />
        <NButton size="small" :loading="loading" :disabled="!cureNo" @click="load">刷新</NButton>
      </div>
    </div>

    <div class="tasks-body">
      <div v-if="error" class="pane-error">
        <span>{{ error }}</span>
        <NButton size="small" @click="load">重试</NButton>
      </div>
      <div v-if="!cureNo" class="pane-empty">
        <NEmpty description="请先选择病人" />
      </div>
      <NSpin v-else :show="loading" class="tasks-spin" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
        <div class="table-host">
          <NScrollbar class="list-scroll">
            <NurseTaskComboList
              :rows="visible"
              :completing-id="completingId"
              :show-plain-status="filter === 'all'"
              @complete="onComplete"
              @fill="openSheetFill"
              @view-evidence="openEvidenceView"
            />
          </NScrollbar>
        </div>
      </NSpin>
    </div>

    <SheetTaskDrawer
      v-model:show="sheetDrawerShow"
      :task="sheetTask"
      :patient="clinicalPatient"
      @done="onSheetDone"
    />

    <CareEvidenceCompleteModal
      v-model:show="careEvidenceModalShow"
      :task="qcTask"
      :ward-code="clinicalPatient?.wardId"
      :mode="careEvidenceMode"
      @done="load"
    />
  </div>
</template>

<style scoped src="../styles/tasks-shell.css"></style>

<style scoped>
.op-empty {
  color: var(--color-text-muted);
}
</style>
