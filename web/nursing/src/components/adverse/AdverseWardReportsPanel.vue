<script setup lang="ts">
import { computed, h, onMounted, onUnmounted, ref, watch } from 'vue'
import { NButton, NDataTable, NSelect, NTag, useMessage } from 'naive-ui'
import type { DataTableColumns, SelectOption } from 'naive-ui'
import {
  getScopeAdverseEvent,
  listScopeAdverseEvents,
  type AdverseEventItem,
} from '../../api/adverseEvents'
import AdverseEventDetailModal from '../AdverseEventDetailModal.vue'
import { onRealtimeEvent, type RealtimeEvent } from '../../api/realtime'
import {
  createDebouncedReload,
  realtimeEventMatchesWard,
} from '../../composables/useRealtimeReload'
import { useWorkingWard } from '../../composables/useWorkingWard'
import { adverseEventStatusType } from '../../utils/adverseEventStatus'
import { ADVERSE_STATUS_OPTIONS } from '../../utils/adverseStatus'
import { formatDateTime, formatPatientLabel } from '../../utils/format'
import { createTablePagination, resetTablePage } from '../../utils/tablePagination'
import NurseLoading from '../../components/NurseLoading.vue'

const message = useMessage()
const { wardMatchKeys, wardName } = useWorkingWard()

const loading = ref(false)
const detailLoading = ref(false)
const rows = ref<AdverseEventItem[]>([])
const filterStatus = ref<string | null>(null)
const detailShow = ref(false)
const detail = ref<AdverseEventItem | null>(null)
const pagination = createTablePagination(20)

const STATUS_OPTIONS: SelectOption[] = ADVERSE_STATUS_OPTIONS

const displayRows = computed(() => {
  const keys = [...wardMatchKeys.value].map((s) => s.trim().toUpperCase()).filter(Boolean)
  if (keys.length === 0) return rows.value
  return rows.value.filter((r) => {
    const w = (r.wardCode ?? '').trim().toUpperCase()
    return !w || keys.includes(w)
  })
})

async function load() {
  loading.value = true
  try {
    rows.value = await listScopeAdverseEvents({ status: filterStatus.value })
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
    detail.value = await getScopeAdverseEvent(id)
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载详情失败')
    detailShow.value = false
  } finally {
    detailLoading.value = false
  }
}

onMounted(() => void load())
watch(filterStatus, () => void load())
watch(wardMatchKeys, () => resetTablePage(pagination))

let pendingDetailId: number | null = null
const rtReload = createDebouncedReload(async () => {
  await load()
  const id = pendingDetailId
  pendingDetailId = null
  if (id != null && detailShow.value) await openDetail(id)
})
const stopRt = onRealtimeEvent((e: RealtimeEvent) => {
  if (e.type !== 'ADVERSE_CHANGED') return
  if (!realtimeEventMatchesWard(e.wardCode, wardMatchKeys.value)) return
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
    width: 110,
    render: (r) => formatPatientLabel(r.bedNo, r.patientName) || '—',
  },
  {
    title: '上报人',
    key: 'reporterName',
    width: 90,
    render: (r) => r.reporterName || r.reporterEmpNo || '—',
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
        本病区台账
        <span v-if="wardName">（{{ wardName }}）</span>
        ：按工作病区过滤数据范围。只读；分析/关单请到质控工作台。
      </p>
      <div class="right">
        <NSelect
          v-model:value="filterStatus"
          :options="STATUS_OPTIONS"
          clearable
          placeholder="状态"
          style="width: 130px"
          size="small"
        />
        <NButton size="small" :loading="loading" @click="load">刷新</NButton>
      </div>
    </div>
    <div class="body">
      <NDataTable
        :loading="loading"
        :columns="columns"
        :data="displayRows"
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
      title="不良事件详情"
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
