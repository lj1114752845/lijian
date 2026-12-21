<script setup lang="ts">
import { h, onMounted, ref } from 'vue'
import { NButton, NDataTable, NTag, useMessage } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import { listMyKpiAlerts, type KpiAlert } from '../api/kpiAlerts'
import { useRealtimeReload } from '../composables/useRealtimeReload'
import { createTablePagination, resetTablePage } from '../utils/tablePagination'
import NurseLoading from '../components/NurseLoading.vue'

const message = useMessage()
const loading = ref(false)
const rows = ref<KpiAlert[]>([])
const pagination = createTablePagination(20)

async function load() {
  loading.value = true
  try {
    rows.value = await listMyKpiAlerts()
    resetTablePage(pagination)
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

onMounted(() => void load())
useRealtimeReload(load, { types: ['KPI_CHANGED'] })

function formatRate(r: KpiAlert): string {
  if (r.rate == null) return '—'
  const n = Number(r.rate)
  if (r.unit === 'COUNT') return `${n}${r.unitLabel}`
  return `${n.toFixed(3)}${r.unitLabel}`
}

const columns: DataTableColumns<KpiAlert> = [
  {
    title: '粒度',
    key: 'periodTypeLabel',
    width: 72,
    render: (r) => r.periodTypeLabel || r.periodType,
  },
  { title: '周期', key: 'periodKey', width: 110 },
  {
    title: '病区',
    key: 'wardName',
    width: 120,
    render: (r) => r.wardName || r.wardCode,
  },
  { title: '指标', key: 'indicatorName', minWidth: 120 },
  {
    title: '实际',
    key: 'rate',
    width: 110,
    render: (r) => formatRate(r),
  },
  {
    title: '目标',
    key: 'targetValue',
    width: 90,
    render: (r) => (r.targetValue == null ? '—' : String(r.targetValue)),
  },
  {
    title: '分子/分母',
    key: 'numerator',
    width: 120,
    render: (r) => `${r.numerator} / ${r.denominator}`,
  },
  {
    title: '状态',
    key: 'alert',
    width: 80,
    render: () => h(NTag, { size: 'small', type: 'error', bordered: false }, () => '超标'),
  },
]
</script>

<template>
  <div class="page">
    <div class="toolbar">
      <p class="hint">
        质控确认发布后，本病区超目标敏感指标会出现在此（近 6 个统计月）。目标为 0
        表示有发生即关注。仅展示已确认且超标项。
      </p>
      <div class="right">
        <NButton size="small" :loading="loading" @click="load">刷新</NButton>
      </div>
    </div>
    <div class="body">
      <NDataTable
        :loading="loading"
        :columns="columns"
        :data="rows"
        :row-key="(r: KpiAlert) => r.valueId"
        :bordered="false"
        size="small"
        flex-height
        :pagination="pagination"
      >
        <template #loading><NurseLoading :size="88" text="加载中…" /></template>
      </NDataTable>
    </div>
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
