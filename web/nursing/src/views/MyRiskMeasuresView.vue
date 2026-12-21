<script setup lang="ts">
import { computed, h, onMounted, ref } from 'vue'
import {
  NButton,
  NDataTable,
  NDescriptions,
  NDescriptionsItem,
  NEmpty,
  NModal,
  NSelect,
  NSpin,
  NTag,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import {
  RISK_STATUS_OPTIONS,
  getRiskCase,
  listRiskCases,
  type QcRiskCase,
} from '../api/riskCases'
import { useRealtimeReload } from '../composables/useRealtimeReload'
import { formatPatientLabel } from '../utils/format'
import { createTablePagination, resetTablePage } from '../utils/tablePagination'
import NurseLoading from '../components/NurseLoading.vue'

const message = useMessage()
const loading = ref(false)
const detailLoading = ref(false)
const rows = ref<QcRiskCase[]>([])
const filterStatus = ref<string | null>(null)
const detailShow = ref(false)
const detail = ref<QcRiskCase | null>(null)
const pagination = createTablePagination(20)

async function load() {
  loading.value = true
  try {
    rows.value = await listRiskCases({ status: filterStatus.value })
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
    detail.value = await getRiskCase(id)
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载详情失败')
    detailShow.value = false
  } finally {
    detailLoading.value = false
  }
}

onMounted(() => void load())
useRealtimeReload(load, { types: ['RISK_CHANGED'] })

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
    width: 110,
    render: (r) =>
      h(NTag, { size: 'small', type: 'warning', bordered: false }, () => r.riskName || r.riskCode),
  },
  { title: '等级', key: 'riskLevelLabel', width: 72 },
  {
    title: '状态',
    key: 'status',
    width: 90,
    render: (r) =>
      h(NTag, { size: 'small', type: statusType(r.status), bordered: false }, () => r.statusLabel),
  },
  {
    title: '患者',
    key: 'patientName',
    width: 140,
    render: (r) => formatPatientLabel(r.bedNo, r.patientName, r.cureNo) || '—',
  },
  {
    title: '病区',
    key: 'wardCode',
    width: 100,
    render: (r) => r.wardCode || '—',
  },
  {
    title: '待办措施',
    key: 'openMeasureCount',
    width: 88,
    render: (r) => (r.openMeasureCount > 0 ? String(r.openMeasureCount) : '—'),
  },
  {
    title: '责任人',
    key: 'ownerName',
    width: 100,
    render: (r) => r.ownerName || '—',
  },
  {
    title: '入监',
    key: 'enrolledAt',
    width: 160,
    ellipsis: { tooltip: true },
    render: (r) => r.enrolledAt || '—',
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
        本病区高危风险个案（只读）。加码措施执行请到「护理任务」（带质控风险角标）。
      </p>
      <div class="right">
        <NSelect
          v-model:value="filterStatus"
          :options="RISK_STATUS_OPTIONS"
          clearable
          placeholder="个案状态"
          style="width: 120px"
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
        :row-key="(r: QcRiskCase) => r.id"
        :bordered="false"
        size="small"
        flex-height
        :pagination="pagination"
      >
        <template #loading><NurseLoading :size="88" text="加载中…" /></template>
      </NDataTable>
    </div>
    <NModal
      v-model:show="detailShow"
      preset="card"
      title="高危风险详情"
      style="width: min(720px, 94vw)"
      :bordered="false"
    >
      <NSpin :show="detailLoading" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
        <template v-if="detail">
          <NDescriptions label-placement="left" :column="2" size="small">
            <NDescriptionsItem label="单号">{{ detail.caseNo }}</NDescriptionsItem>
            <NDescriptionsItem label="状态">
              <NTag size="small" :type="statusType(detail.status)" :bordered="false">
                {{ detail.statusLabel }}
              </NTag>
            </NDescriptionsItem>
            <NDescriptionsItem label="风险">
              {{ detail.riskName || detail.riskCode }} · {{ detail.riskLevelLabel }}
            </NDescriptionsItem>
            <NDescriptionsItem label="来源">{{ detail.sourceLabel || '—' }}</NDescriptionsItem>
            <NDescriptionsItem label="患者" :span="2">
              {{ formatPatientLabel(detail.bedNo, detail.patientName, detail.cureNo) || '—' }}
            </NDescriptionsItem>
            <NDescriptionsItem label="病区">{{ detail.wardCode || '—' }}</NDescriptionsItem>
            <NDescriptionsItem label="责任人">
              {{ detail.ownerName || detail.ownerEmpNo || '—' }}
            </NDescriptionsItem>
            <NDescriptionsItem label="入监">{{ detail.enrolledAt || '—' }}</NDescriptionsItem>
            <NDescriptionsItem label="转归">
              {{ detail.clearedAt || '—' }}
              <span v-if="detail.clearReasonLabel">（{{ detail.clearReasonLabel }}）</span>
            </NDescriptionsItem>
            <NDescriptionsItem v-if="detail.clearNote" label="转归说明" :span="2">
              {{ detail.clearNote }}
            </NDescriptionsItem>
          </NDescriptions>
          <div v-if="(detail.measures?.length ?? 0) > 0" class="block">
            <div class="block-title">加码措施</div>
            <ul class="plain-list">
              <li v-for="m in detail.measures || []" :key="m.id">
                {{ m.content }}
                <NTag size="tiny" :bordered="false" style="margin-left: 6px">
                  {{ m.statusLabel }}
                </NTag>
                <span v-if="m.ownerName" class="muted"> · {{ m.ownerName }}</span>
              </li>
            </ul>
          </div>
        </template>
        <NEmpty v-else description="暂无详情" />
      </NSpin>
    </NModal>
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

.block {
  margin-top: 16px;
}

.block-title {
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 8px;
}

.plain-list {
  margin: 0;
  padding-left: 18px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--color-text);
}

.muted {
  color: var(--color-text-muted);
  font-size: 12px;
}
</style>
