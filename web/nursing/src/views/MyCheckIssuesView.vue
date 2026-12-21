<script setup lang="ts">
import { computed, h, onMounted, onUnmounted, ref } from 'vue'
import { NButton, NDataTable, NSelect, NTag, useMessage } from 'naive-ui'
import type { DataTableColumns, SelectOption } from 'naive-ui'
import {
  PLAN_STATUS_OPTIONS,
  getCheckPlan,
  listCheckPlans,
  type QcCheckPlan,
} from '../api/checkPlans'
import { createDebouncedReload } from '../composables/useRealtimeReload'
import { onRealtimeEvent, type RealtimeEvent } from '../api/realtime'
import { createTablePagination, resetTablePage } from '../utils/tablePagination'
import NurseLoading from '../components/NurseLoading.vue'
import MyCheckPlanDetailModal from '../components/MyCheckPlanDetailModal.vue'

const message = useMessage()
const loading = ref(false)
const detailLoading = ref(false)
const rows = ref<QcCheckPlan[]>([])
const filterStatus = ref<string | null>(null)
const detailShow = ref(false)
const detail = ref<QcCheckPlan | null>(null)
const pagination = createTablePagination(20)

const STATUS_OPTIONS: SelectOption[] = PLAN_STATUS_OPTIONS

async function load() {
  loading.value = true
  try {
    rows.value = await listCheckPlans(filterStatus.value)
    resetTablePage(pagination)
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function openDetail(id: number) {
  detailShow.value = true
  detailLoading.value = true
  try {
    detail.value = await getCheckPlan(id)
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载详情失败')
    detailShow.value = false
  } finally {
    detailLoading.value = false
  }
}

onMounted(() => void load())

let pendingDetailId: number | null = null
const rtReload = createDebouncedReload(async () => {
  await load()
  const id = pendingDetailId
  pendingDetailId = null
  if (id != null && detailShow.value) await openDetail(id)
})
const stopRt = onRealtimeEvent((e: RealtimeEvent) => {
  if (e.type !== 'CHECK_CHANGED') return
  if (detailShow.value && detail.value && e.planId === detail.value.id) {
    pendingDetailId = detail.value.id
  }
  rtReload.schedule()
})
onUnmounted(() => {
  rtReload.dispose()
  stopRt()
})

function planStatusType(status: string): 'default' | 'info' | 'success' | 'warning' | 'error' {
  if (status === 'CLOSED' || status === 'DONE') return 'success'
  if (status === 'IMPROVING') return 'warning'
  if (status === 'IN_PROGRESS') return 'info'
  if (status === 'CANCELLED') return 'error'
  return 'default'
}

const columns = computed<DataTableColumns<QcCheckPlan>>(() => [
  { title: '单号', key: 'planNo', width: 150, ellipsis: { tooltip: true } },
  { title: '标题', key: 'title', minWidth: 140, ellipsis: { tooltip: true } },
  {
    title: '检查表',
    key: 'checklistName',
    width: 140,
    ellipsis: { tooltip: true },
    render: (r) => r.checklistName || r.checklistCode || '—',
  },
  {
    title: '病区',
    key: 'wardName',
    width: 110,
    render: (r) => r.wardName || r.wardCode || '—',
  },
  {
    title: '执行人',
    key: 'assigneeName',
    width: 100,
    render: (r) => r.assigneeName || r.assigneeEmpNo || '—',
  },
  {
    title: '计划日',
    key: 'plannedDate',
    width: 110,
    render: (r) => r.plannedDate || '—',
  },
  {
    title: '状态',
    key: 'status',
    width: 100,
    render: (r) =>
      h(
        NTag,
        { size: 'small', type: planStatusType(r.status), bordered: false },
        () => r.statusLabel,
      ),
  },
  {
    title: '操作',
    key: 'ops',
    width: 80,
    render: (r) =>
      h(
        NButton,
        { size: 'small', quaternary: true, type: 'primary', onClick: () => void openDetail(r.id) },
        () => '详情',
      ),
  },
])
</script>

<template>
  <div class="page">
    <div class="toolbar">
      <p class="hint">
        本病区质控检查计划（只读）。自查交证与问题整改请到「质控记录 → 质控任务」执行。
      </p>
      <div class="right">
        <NSelect
          v-model:value="filterStatus"
          :options="STATUS_OPTIONS"
          clearable
          placeholder="计划状态"
          style="width: 130px"
          size="small"
          @update:value="load"
        />
        <NButton size="small" :loading="loading" @click="load">刷新</NButton>
      </div>
    </div>
    <div class="body">
      <NDataTable
        :loading="loading"
        :columns="columns"
        :data="rows"
        :row-key="(r: QcCheckPlan) => r.id"
        :bordered="false"
        size="small"
        flex-height
        :pagination="pagination"
      >
        <template #loading><NurseLoading :size="88" text="加载中…" /></template>
      </NDataTable>
    </div>

    <MyCheckPlanDetailModal
      v-model:show="detailShow"
      :loading="detailLoading"
      :detail="detail"
    />
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
  height: 100%;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  overflow: hidden;
  background: var(--color-surface);
}

.toolbar {
  flex-shrink: 0;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 16px;
  border-bottom: 1px solid var(--color-border);
}

.hint {
  margin: 0;
  flex: 1;
  min-width: 0;
  font-size: 12px;
  line-height: 1.45;
  color: var(--color-text-muted);
}

.right {
  display: flex;
  flex-shrink: 0;
  align-items: center;
  gap: 8px;
}

.body {
  flex: 1;
  min-height: 0;
  padding: 12px 16px 16px;
  display: flex;
  flex-direction: column;
}

.body > .n-data-table {
  flex: 1;
  height: 100%;
}
</style>
