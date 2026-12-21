<script setup lang="ts">
import { computed, h, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { NButton, NDataTable, NEmpty, NSpin, NTabPane, NTabs, useMessage } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import { fetchLabExam, type CriticalValue, type ExamReport, type LabReport } from '../api/orders'
import { onRealtimeEvent } from '../api/realtime'
import { createDebouncedReload } from '../composables/useRealtimeReload'
import { formatDateTime } from '../utils/format'
import { createTablePagination, resetTablePage } from '../utils/tablePagination'
import NurseLoading from '../components/NurseLoading.vue'

const props = withDefaults(
  defineProps<{
    /** 主菜单嵌入时传入；临床页仍读 query.cureNo */
    cureNo?: string | null
    emptyHint?: string
    embedded?: boolean
  }>(),
  {
    cureNo: undefined,
    emptyHint: '请先选择病人',
    embedded: false,
  },
)

const route = useRoute()
const message = useMessage()
const cureNo = computed(() => {
  const fromProp = (props.cureNo ?? '').trim()
  if (fromProp) return fromProp
  return String(route.query.cureNo ?? '').trim()
})
const loading = ref(false)
const labs = ref<LabReport[]>([])
const exams = ref<ExamReport[]>([])
const criticalValues = ref<CriticalValue[]>([])
const labPagination = createTablePagination(20)
const examPagination = createTablePagination(20)
const criticalPagination = createTablePagination(20)

async function load() {
  if (!cureNo.value) {
    labs.value = []
    exams.value = []
    criticalValues.value = []
    return
  }
  loading.value = true
  try {
    const bundle = await fetchLabExam(cureNo.value)
    labs.value = bundle.labs
    exams.value = bundle.exams
    criticalValues.value = bundle.criticalValues ?? []
    resetTablePage(labPagination)
    resetTablePage(examPagination)
    resetTablePage(criticalPagination)
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

const labCols: DataTableColumns<LabReport> = [
  { title: '报告号', key: 'reportId', width: 140 },
  {
    title: '时间',
    key: 'reportTime',
    width: 160,
    render: (r) => (r.reportTime ? formatDateTime(r.reportTime) : '—'),
  },
  {
    title: '结果摘要',
    key: 'items',
    minWidth: 240,
    render: (r) =>
      r.items
        .map((i) => `${i.itemName ?? i.itemCode ?? ''} ${i.resultValue ?? ''}${i.resultUnit ?? ''}${i.abnormalFlag ? `(${i.abnormalFlag})` : ''}`)
        .join('；') || '—',
  },
  { title: '报告人', key: 'labDoctorName', width: 100, render: (r) => r.labDoctorName || '—' },
  {
    title: '报告',
    key: 'sourceUrl',
    width: 90,
    render: (r) =>
      r.sourceUrl
        ? h('a', { href: r.sourceUrl, target: '_blank', rel: 'noopener noreferrer', class: 'report-link' }, '查看报告')
        : '—',
  },
]

const examCols: DataTableColumns<ExamReport> = [
  { title: '检查', key: 'examName', minWidth: 140 },
  {
    title: '时间',
    key: 'reportTime',
    width: 160,
    render: (r) => (r.reportTime ? formatDateTime(r.reportTime) : '—'),
  },
  { title: '所见', key: 'findings', minWidth: 180, ellipsis: { tooltip: true }, render: (r) => r.findings || '—' },
  { title: '结论', key: 'conclusion', minWidth: 160, ellipsis: { tooltip: true }, render: (r) => r.conclusion || '—' },
  {
    title: '影像',
    key: 'reportImageUrl',
    width: 90,
    render: (r) =>
      r.reportImageUrl
        ? h('a', { href: r.reportImageUrl, target: '_blank', rel: 'noopener noreferrer', class: 'report-link' }, '查看影像')
        : '—',
  },
]

function criticalKindLabel(kind: string | null | undefined): string {
  const k = (kind ?? '').trim().toUpperCase()
  if (k === 'EXAM') return '检查'
  if (k === 'LAB') return '检验'
  return '—'
}

function criticalStatusText(row: CriticalValue): string {
  if (row.status === 1) return '已签收'
  if (row.status === -1) return row.overdue ? '待签收·已超时' : '待签收'
  if (row.status === 2) return '已取消'
  if (row.status === 4) return '已作废'
  return '—'
}

function responseText(minutes: number | null | undefined): string {
  if (minutes == null) return '—'
  if (minutes < 60) return `${minutes} 分钟`
  const hour = Math.floor(minutes / 60)
  const rest = minutes % 60
  return rest === 0 ? `${hour} 小时` : `${hour} 小时${rest} 分`
}

const criticalCols: DataTableColumns<CriticalValue> = [
  { title: '类别', key: 'kind', width: 72, render: (r) => criticalKindLabel(r.kind) },
  { title: '项目', key: 'itemName', minWidth: 120, render: (r) => r.itemName || '—' },
  {
    title: '结果',
    key: 'resultValue',
    width: 150,
    render: (r) => h('span', { class: 'critical-result' }, `${r.resultValue ?? '—'}${r.resultUnit ?? ''}`),
  },
  { title: '级别', key: 'criticalLevel', width: 80, render: (r) => r.criticalLevel || '—' },
  {
    title: '报告时间',
    key: 'reportTime',
    width: 160,
    render: (r) => (r.reportTime ? formatDateTime(r.reportTime) : '—'),
  },
  {
    title: '状态',
    key: 'status',
    width: 130,
    render: (r) =>
      h('span', { class: ['critical-status', `s-${r.status}`, { overdue: r.overdue }] }, criticalStatusText(r)),
  },
  { title: '签收人', key: 'signOffName', width: 100, render: (r) => r.signOffName || r.signOffBy || '—' },
  {
    title: '签收时间',
    key: 'signOffAt',
    width: 160,
    render: (r) => (r.signOffAt ? formatDateTime(r.signOffAt) : '—'),
  },
  { title: '响应', key: 'responseMinutes', width: 110, render: (r) => responseText(r.responseMinutes) },
]

onMounted(() => void load())
watch(cureNo, () => void load())

const { schedule: scheduleReload, dispose: disposeReload } = createDebouncedReload(load)
const stopRealtime = onRealtimeEvent((e) => {
  const op = (e.op ?? '').toUpperCase()
  const current = cureNo.value.trim()
  if (e.cureNo && current && e.cureNo.trim().toUpperCase() !== current.toUpperCase()) return
  if (e.type === 'PATIENT_CHANGED') {
    if (op === 'LAB' || op === 'EXAM') scheduleReload()
    return
  }
  if (e.type !== 'TASK_CHANGED') return
  // 危急值纳入/取消/更新用 CRITICAL_* 操作码；任意端签收发 COMPLETE，taskId 指向危急值
  if (op.includes('CRITICAL')) {
    scheduleReload()
    return
  }
  if (op === 'COMPLETE' && e.taskId && criticalValues.value.some((v) => v.id === e.taskId)) {
    scheduleReload()
  }
})
onUnmounted(() => {
  disposeReload()
  stopRealtime()
})
</script>

<template>
  <div class="page" :class="{ embedded }">
    <div v-if="!cureNo" class="empty"><NEmpty :description="emptyHint" /></div>
    <NSpin v-else :show="loading" class="spin" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
      <div v-if="!embedded" class="toolbar">
        <NButton size="small" @click="load">刷新</NButton>
      </div>
      <NTabs type="line" size="small" class="tabs">
        <NTabPane name="lab" tab="检验">
          <NDataTable
            :columns="labCols"
            :data="labs"
            size="small"
            :bordered="false"
            flex-height
            :pagination="labPagination"
          />
        </NTabPane>
        <NTabPane name="exam" tab="检查">
          <NDataTable
            :columns="examCols"
            :data="exams"
            size="small"
            :bordered="false"
            flex-height
            :pagination="examPagination"
          />
        </NTabPane>
        <NTabPane name="critical" tab="危急值">
          <p v-if="criticalValues.length" class="critical-hint">
            待签收的危急值会由强制弹窗提醒；此处仅用于查看记录。
          </p>
          <NDataTable
            :columns="criticalCols"
            :data="criticalValues"
            size="small"
            :bordered="false"
            flex-height
            :pagination="criticalPagination"
          />
        </NTabPane>
      </NTabs>
    </NSpin>
  </div>
</template>

<style scoped>
.page {
  padding: 12px 16px;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 10px;
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
}
.page.embedded {
  height: 100%;
  border: none;
  border-radius: 0;
  overflow: hidden;
}
.spin {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.page :deep(.n-spin-container),
.page :deep(.n-spin-content) {
  flex: 1;
  min-height: 0;
  height: 100% !important;
  display: flex;
  flex-direction: column;
}
.tabs {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.tabs :deep(.n-tabs-pane-wrapper) {
  flex: 1;
  min-height: 0;
}
.tabs :deep(.n-tab-pane) {
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.tabs :deep(.n-data-table) {
  flex: 1;
  min-height: 0;
}
.toolbar {
  display: flex;
  justify-content: flex-end;
  margin-bottom: 8px;
}
.empty {
  padding: 48px;
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}
.report-link {
  color: var(--color-primary);
  text-decoration: none;
  white-space: nowrap;
}
.report-link:hover {
  text-decoration: underline;
}
.critical-result {
  color: var(--color-error);
  font-weight: 700;
}
.critical-status {
  font-weight: 600;
}
.critical-status.s--1 {
  color: var(--color-error);
}
.critical-status.s-1 {
  color: var(--color-success);
}
.critical-status.s-2,
.critical-status.s-3,
.critical-status.s-4 {
  color: var(--color-text-muted);
}
.critical-hint {
  margin: 0 0 8px;
  font-size: 12px;
  color: var(--color-text-muted);
}
</style>
