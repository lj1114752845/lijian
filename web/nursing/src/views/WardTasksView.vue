<script setup lang="ts">
import { watch } from 'vue'
import {
  NButton,
  NEmpty,
  NScrollbar,
  NSelect,
  NSpin,
  NSwitch,
  useMessage,
} from 'naive-ui'
import NurseTaskComboList from '../components/NurseTaskComboList.vue'
import SheetTaskDrawer from '../components/SheetTaskDrawer.vue'
import CareEvidenceCompleteModal from '../components/CareEvidenceCompleteModal.vue'
import TimelineGrid from '../components/TimelineGrid.vue'
import { useWardTasks } from '../composables/useWardTasks'
import { NURSE_TASK_STATUS_TABS } from '../utils/nurseTaskStatus'
import { NURSE_TASK_TYPE_TABS } from '../utils/nurseTaskType'
import NurseLoading from '../components/NurseLoading.vue'

const message = useMessage()
const {
  wardCode,
  uiNotice,
  loading,
  error,
  completingId,
  viewMode,
  timelineStartTime,
  timelineItems,
  timelineLoading,
  cureNos,
  filter,
  typeFilter,
  myPatientsOnly,
  sheetDrawerShow,
  sheetTask,
  sheetPatient,
  careEvidenceModalShow,
  careEvidenceMode,
  qcTask,
  pendingCount,
  patientOptions,
  visible,
  shownRows,
  hasMore,
  refresh,
  loadMore,
  onComplete,
  openEvidenceView,
  openSheetFill,
  onSheetDone,
} = useWardTasks()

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
      <div v-if="viewMode === 'list'" class="tasks-tabs" role="tablist">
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
        <div class="tasks-view-switch" role="tablist" aria-label="视图切换">
          <button
            type="button"
            role="tab"
            class="tasks-view-btn"
            :class="{ active: viewMode === 'list' }"
            :aria-selected="viewMode === 'list'"
            @click="viewMode = 'list'"
          >
            列表
          </button>
          <button
            type="button"
            role="tab"
            class="tasks-view-btn"
            :class="{ active: viewMode === 'timeline' }"
            :aria-selected="viewMode === 'timeline'"
            @click="viewMode = 'timeline'"
          >
            时间轴
          </button>
        </div>
        <template v-if="viewMode === 'list'">
          <NSelect
            v-model:value="typeFilter"
            :options="NURSE_TASK_TYPE_TABS.map((t) => ({ label: t.label, value: t.key }))"
            style="width: 128px"
            size="small"
          />
        </template>
        <NSelect
          v-model:value="cureNos"
          :options="patientOptions"
          multiple
          clearable
          filterable
          max-tag-count="responsive"
          placeholder="全部病人"
          style="width: 260px"
          size="small"
        />
        <label class="tasks-my-patients">
          <NSwitch v-model:value="myPatientsOnly" size="small" />
          <span>我的管辖</span>
        </label>
        <NButton
          size="small"
          :loading="viewMode === 'timeline' ? timelineLoading : loading"
          :disabled="!wardCode"
          @click="refresh"
        >
          刷新
        </NButton>
      </div>
    </div>

    <div class="tasks-body">
      <div v-if="error" class="pane-error">
        <span>{{ error }}</span>
        <NButton size="small" @click="refresh">重试</NButton>
      </div>
      <div v-if="!wardCode" class="pane-empty">
        <NEmpty description="请先在顶栏选择科室或病区" />
      </div>
      <NSpin v-else-if="viewMode === 'list'" :show="loading" class="tasks-spin" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
        <div class="table-host">
          <NScrollbar class="list-scroll">
            <NurseTaskComboList
              :rows="shownRows"
              :completing-id="completingId"
              show-patient
              :show-plain-status="filter === 'all'"
              @complete="onComplete"
              @fill="openSheetFill"
              @view-evidence="openEvidenceView"
            />
          </NScrollbar>
          <div v-if="visible.length > 0" class="list-more">
            <span class="list-more-meta">已显示 {{ shownRows.length }} / {{ visible.length }}</span>
            <NButton v-if="hasMore" size="small" quaternary @click="loadMore">加载更多</NButton>
            <span v-else class="list-more-end">已全部加载</span>
          </div>
        </div>
      </NSpin>
      <NSpin v-else :show="timelineLoading" class="tasks-spin" :rotate="false" :size="72">
        <template #icon><NurseLoading :size="72" text="" bare /></template>
        <template #description>加载中…</template>
        <div class="timeline-host">
          <TimelineGrid mode="nurse" :start-time="timelineStartTime" :items="timelineItems" />
        </div>
      </NSpin>
    </div>

    <SheetTaskDrawer
      v-model:show="sheetDrawerShow"
      :task="sheetTask"
      :patient="sheetPatient"
      @done="onSheetDone"
    />

    <CareEvidenceCompleteModal
      v-model:show="careEvidenceModalShow"
      :task="qcTask"
      :ward-code="wardCode"
      :mode="careEvidenceMode"
      @done="refresh"
    />
  </div>
</template>

<style scoped src="../styles/tasks-shell.css"></style>

