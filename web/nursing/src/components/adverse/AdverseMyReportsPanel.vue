<script setup lang="ts">
import { computed, h, onMounted, onUnmounted, ref } from 'vue'
import { NButton, NDataTable, NSelect, NTag, useMessage } from 'naive-ui'
import type { DataTableColumns, SelectOption } from 'naive-ui'
import {
  getMyAdverseEvent,
  listMyAdverseEvents,
  type AdverseEventItem,
} from '../../api/adverseEvents'
import AdverseEventDetailModal from '../AdverseEventDetailModal.vue'
import { createDebouncedReload } from '../../composables/useRealtimeReload'
import { onRealtimeEvent, type RealtimeEvent } from '../../api/realtime'
import { adverseEventStatusType } from '../../utils/adverseEventStatus'
import { ADVERSE_STATUS_OPTIONS } from '../../utils/adverseStatus'
import { formatDateTime, formatPatientLabel } from '../../utils/format'
import { createTablePagination, resetTablePage } from '../../utils/tablePagination'
import NurseLoading from '../../components/NurseLoading.vue'

const message = useMessage()
const loading = ref(false)
const detailLoading = ref(false)
const rows = ref<AdverseEventItem[]>([])
const filterStatus = ref<string | null>(null)
const detailShow = ref(false)
const detail = ref<AdverseEventItem | null>(null)
const pagination = createTablePagination(20)

const STATUS_OPTIONS: SelectOption[] = ADVERSE_STATUS_OPTIONS

async function load() {
  loading.value = true
  try {
    rows.value = await listMyAdverseEvents(filterStatus.value)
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
    detail.value = await getMyAdverseEvent(id)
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
  if (e.type !== 'ADVERSE_CHANGED') return
  if (detailShow.value && detail.value && e.eventId === detail.value.id) {
    pendingDetailId = detail.value.id
  }
  rtReload.schedule()
})
onUnmounted(() => {
  rtReload.dispose()
  stopRt()
})

function formatOccurred(raw: string): string {
  if (!raw) return '—'
  return formatDateTime(raw) || raw.replace('T', ' ').slice(0, 19)
}

const columns = computed<DataTableColumns<AdverseEventItem>>(() => [
  { title: '单号', key: 'eventNo', width: 140, ellipsis: { tooltip: true } },
  { title: '标题', key: 'title', minWidth: 140, ellipsis: { tooltip: true } },
  { title: '类型', key: 'eventTypeLabel', width: 88 },
  { title: '等级', key: 'severityLabel', width: 110, ellipsis: { tooltip: true } },
  {
    title: '患者',
    key: 'patientName',
    width: 100,
    render: (r) => formatPatientLabel(r.bedNo, r.patientName) || '—',
  },
  {
    title: '发生时间',
    key: 'occurredAt',
    width: 160,
    render: (r) => formatOccurred(r.occurredAt),
  },
  {
    title: '状态',
    key: 'status',
    width: 90,
    render: (r) =>
      h(NTag, { size: 'small', type: adverseEventStatusType(r.status), bordered: false }, () => r.statusLabel),
  },
  {
    title: '退回意见',
    key: 'reviewComment',
    minWidth: 120,
    ellipsis: { tooltip: true },
    render: (r) => (r.status === 'RETURNED' ? r.reviewComment || '—' : '—'),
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
  <div class="panel">
    <div class="toolbar">
      <p class="hint">
        本人上报：评估归档后进入质控。可看详情与措施；已退回需新填发生报告。整改措施请到「质控任务」执行。
      </p>
      <div class="right">
        <NSelect
          v-model:value="filterStatus"
          :options="STATUS_OPTIONS"
          clearable
          placeholder="状态"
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
        :row-key="(r: AdverseEventItem) => r.id"
        :bordered="false"
        size="small"
        flex-height
        :pagination="pagination"
      >
        <template #loading><NurseLoading :size="88" text="加载中…" /></template>
      </NDataTable>
    </div>
    <AdverseEventDetailModal
      v-model:show="detailShow"
      :loading="detailLoading"
      :event="detail"
      title="我的上报详情"
    />
  </div>
</template>

<style scoped>
.panel {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
  height: 100%;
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
  gap: 10px;
  align-items: center;
  flex-shrink: 0;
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
