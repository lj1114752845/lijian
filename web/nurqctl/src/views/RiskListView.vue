<script setup lang="ts">
import { computed, h, onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  NButton,
  NDataTable,
  NSelect,
  NSpace,
  NTag,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import {
  RISK_CODE_OPTIONS,
  RISK_STATUS_OPTIONS,
  listRiskCases,
  type QcRiskCase,
} from '../api/risk'
import { useQcRealtimeReload } from '../composables/useQcRealtimeBridge'
import { formatTime } from '../utils/format'
import { createTablePagination, resetTablePage } from '../utils/tablePagination'

const message = useMessage()
const router = useRouter()

const loading = ref(false)
const rows = ref<QcRiskCase[]>([])
const filterStatus = ref<string | null>(null)
const filterCode = ref<string | null>(null)
const pagination = createTablePagination(20)

let loadInFlight = false
async function load() {
  if (loadInFlight) return
  loadInFlight = true
  loading.value = true
  try {
    rows.value = await listRiskCases({
      status: filterStatus.value,
      riskCode: filterCode.value,
    })
    resetTablePage(pagination)
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载失败')
  } finally {
    loading.value = false
    loadInFlight = false
  }
}

function onVis() {
  if (document.visibilityState === 'visible') void load()
}
onMounted(() => {
  void load()
  document.addEventListener('visibilitychange', onVis)
})
onUnmounted(() => {
  document.removeEventListener('visibilitychange', onVis)
})

useQcRealtimeReload(['RISK_CHANGED'], () => load())

function statusType(status: string): 'default' | 'info' | 'success' | 'warning' | 'error' {
  if (status === 'ACTIVE') return 'warning'
  if (status === 'CLEARED') return 'success'
  return 'default'
}

const columns = computed<DataTableColumns<QcRiskCase>>(() => [
  { title: '单号', key: 'caseNo', width: 150, ellipsis: { tooltip: true } },
  {
    title: '风险',
    key: 'riskName',
    width: 100,
    render: (r) => r.riskName || r.riskCode,
  },
  { title: '等级', key: 'riskLevelLabel', width: 72 },
  {
    title: '状态',
    key: 'status',
    width: 120,
    render: (r) => {
      const tags = [
        h(NTag, { size: 'small', type: statusType(r.status), bordered: false }, () => r.statusLabel),
      ]
      const n = r.reopenCount ?? 0
      if (n > 0) {
        tags.push(
          h(NTag, { size: 'small', type: 'info', bordered: false }, () => `再入监×${n}`),
        )
      }
      return h(NSpace, { size: 4 }, () => tags)
    },
  },
  {
    title: '患者',
    key: 'patientName',
    width: 120,
    render: (r) => {
      const bed = (r.bedNo || '').trim()
      const name = (r.patientName || '').trim()
      if (bed && name) return `${bed}床 ${name}`
      return name || bed || r.cureNo
    },
  },
  {
    title: '病区',
    key: 'wardCode',
    width: 100,
    render: (r) => (r.wardCode || '').trim() || '—',
  },
  { title: '来源', key: 'sourceLabel', width: 88 },
  {
    title: '待办措施',
    key: 'openMeasureCount',
    width: 88,
    render: (r) => (r.openMeasureCount > 0 ? String(r.openMeasureCount) : '—'),
  },
  {
    title: '责任护',
    key: 'ownerName',
    width: 100,
    render: (r) => r.ownerName || '—',
  },
  {
    title: '入册时间',
    key: 'enrolledAt',
    width: 160,
    render: (r) => formatTime(r.enrolledAt),
  },
  {
    title: '操作',
    key: 'ops',
    width: 88,
    render: (r) =>
      h(
        NButton,
        { size: 'small', text: true, type: 'primary', onClick: () => router.push(`/risk/${r.id}`) },
        () => '详情',
      ),
  },
])
</script>

<template>
  <div class="page">
    <div class="toolbar">
      <div class="title">高危风险</div>
      <NSpace>
        <NSelect
          v-model:value="filterStatus"
          :options="RISK_STATUS_OPTIONS"
          clearable
          placeholder="状态"
          style="width: 120px"
          @update:value="load"
        />
        <NSelect
          v-model:value="filterCode"
          :options="RISK_CODE_OPTIONS"
          clearable
          placeholder="风险类型"
          style="width: 140px"
          @update:value="load"
        />
        <NButton size="small" :loading="loading" @click="load">刷新</NButton>
      </NSpace>
    </div>
    <div class="body">
      <div class="table-host">
        <NDataTable
          :loading="loading"
          :columns="columns"
          :data="rows"
          :row-key="(r: QcRiskCase) => r.id"
          :bordered="false"
          size="small"
          flex-height
          :pagination="pagination"
        />
      </div>
    </div>
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
  min-height: 0;
  min-width: 0;
  height: 100%;
  width: 100%;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  overflow: hidden;
  background: var(--color-surface);
}

.toolbar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 48px;
  padding: 0 16px;
  border-bottom: 1px solid var(--color-border);
}

.title {
  font-weight: 600;
  font-size: 15px;
}

.body {
  flex: 1 1 auto;
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 0;
}

.table-host {
  flex: 1 1 auto;
  min-height: 0;
  height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
  padding: 12px 16px 16px;
  box-sizing: border-box;
  overflow: hidden;
}

.table-host > .n-data-table {
  flex: 1;
  min-width: 0;
  height: 100%;
}
</style>
