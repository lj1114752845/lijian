<script setup lang="ts">
import { computed, h, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { NButton, NDataTable, NSelect, NTag, useMessage } from 'naive-ui'
import type { DataTableColumns, SelectOption } from 'naive-ui'
import {
  KIND_OPTIONS,
  STATUS_OPTIONS,
  listAdverseEvents,
  type AdverseEvent,
} from '../api/adverse'
import { listDeptLookups, listMetadataLookups } from '../api/lookup'
import { useQcRealtimeReload } from '../composables/useQcRealtimeBridge'
import { adverseEventStatusType } from '../utils/adverseEventStatus'
import { formatTime } from '../utils/format'
import { createTablePagination, resetTablePage } from '../utils/tablePagination'

const message = useMessage()
const router = useRouter()

type OrgMode = 'ALL' | 'DEPT' | 'WARD'

const loading = ref(false)
const rows = ref<AdverseEvent[]>([])
const filterStatus = ref<string | null>(null)
const filterType = ref<string | null>(null)
const filterKind = ref<string | null>(null)
/** 全院 = 权限范围内全部；科室/病区再收窄 */
const orgMode = ref<OrgMode>('ALL')
const filterDeptCode = ref<string | null>(null)
const filterWardCode = ref<string | null>(null)
const deptOptions = ref<SelectOption[]>([])
const wardOptions = ref<SelectOption[]>([])
const typeOptions = ref<SelectOption[]>([])
const pagination = createTablePagination(20)

const statusOptions = STATUS_OPTIONS as SelectOption[]
const kindOptions = KIND_OPTIONS as SelectOption[]

async function loadOrgOptions() {
  try {
    const depts = await listDeptLookups()
    deptOptions.value = depts
      .filter((d) => d.type.toUpperCase() === 'DEPT')
      .map((d) => ({ label: d.name, value: d.code }))
    wardOptions.value = depts
      .filter((d) => d.type.toUpperCase() === 'WARD')
      .map((d) => ({ label: d.name, value: d.code }))
  } catch {
    deptOptions.value = []
    wardOptions.value = []
  }
}

async function loadTypeOptions() {
  try {
    const rows = await listMetadataLookups('ADVERSE_EVENT_TYPE')
    typeOptions.value = rows.map((r) => ({ label: r.name, value: r.code }))
  } catch {
    typeOptions.value = []
  }
}

let loadInFlight: Promise<void> | null = null

async function load() {
  if (orgMode.value === 'DEPT' && !filterDeptCode.value) {
    rows.value = []
    return
  }
  if (orgMode.value === 'WARD' && !filterWardCode.value) {
    rows.value = []
    return
  }
  if (loadInFlight) return loadInFlight
  loading.value = true
  loadInFlight = (async () => {
    try {
      rows.value = await listAdverseEvents({
        status: filterStatus.value,
        eventType: filterType.value,
        occurrenceKind: filterKind.value,
        deptCode: orgMode.value === 'DEPT' ? filterDeptCode.value : null,
        wardCode: orgMode.value === 'WARD' ? filterWardCode.value : null,
      })
      resetTablePage(pagination)
    } catch (e) {
      message.error(e instanceof Error ? e.message : '加载失败')
    } finally {
      loading.value = false
      loadInFlight = null
    }
  })()
  return loadInFlight
}

function setOrgMode(mode: OrgMode) {
  if (orgMode.value === mode) return
  orgMode.value = mode
  if (mode !== 'DEPT') filterDeptCode.value = null
  if (mode !== 'WARD') filterWardCode.value = null
  void load()
}

watch([filterDeptCode, filterWardCode], () => {
  if (orgMode.value === 'DEPT' || orgMode.value === 'WARD') void load()
})

onMounted(() => {
  void loadOrgOptions()
  void loadTypeOptions()
  void load()
})

useQcRealtimeReload(['ADVERSE_CHANGED'], () => load())

function statusType(status: string): 'default' | 'info' | 'success' | 'warning' | 'error' {
  return adverseEventStatusType(status)
}

const columns = computed<DataTableColumns<AdverseEvent>>(() => [
  { title: '单号', key: 'eventNo', width: 150, ellipsis: { tooltip: true } },
  { title: '类型', key: 'eventTypeLabel', width: 88 },
  {
    title: '分类',
    key: 'occurrenceKindLabel',
    width: 80,
    render: (row) =>
      h(
        NTag,
        {
          size: 'small',
          type: row.occurrenceKind === 'HAZARD' ? 'warning' : 'info',
          bordered: false,
        },
        () => row.occurrenceKindLabel || '—',
      ),
  },
  { title: '等级', key: 'severityLabel', width: 120, ellipsis: { tooltip: true } },
  {
    title: '状态',
    key: 'status',
    width: 88,
    render: (row) =>
      h(NTag, { size: 'small', type: statusType(row.status), bordered: false }, () => row.statusLabel),
  },
  {
    title: '患者',
    key: 'patientName',
    minWidth: 160,
    ellipsis: { tooltip: true },
    render: (row) => {
      const name = row.patientName || '—'
      const bed = row.bedNo ? ` · ${row.bedNo}床` : ''
      const ward = row.wardName || row.wardCode
      const wardBit = ward ? ` · ${ward}` : ''
      return `${name}${bed}${wardBit}`
    },
  },
  {
    title: '标题',
    key: 'title',
    minWidth: 140,
    ellipsis: { tooltip: true },
  },
  {
    title: '发生时间',
    key: 'occurredAt',
    width: 160,
    render: (row) => formatTime(row.occurredAt),
  },
  { title: '上报人', key: 'reporterName', width: 88, ellipsis: { tooltip: true } },
  {
    title: '操作',
    key: 'ops',
    width: 72,
    render: (row) =>
      h(
        NButton,
        {
          size: 'small',
          type: 'primary',
          text: true,
          onClick: () => void router.push(`/adverse/${row.id}`),
        },
        () => '详情',
      ),
  },
])
</script>

<template>
  <div class="adverse-page">
    <div class="adverse-toolbar">
      <div class="adverse-toolbar-left">
        <div class="adverse-title">不良事件</div>
        <div class="org-seg" role="tablist" aria-label="组织范围">
          <button
            type="button"
            role="tab"
            class="org-seg-btn"
            :class="{ active: orgMode === 'ALL' }"
            :aria-selected="orgMode === 'ALL'"
            @click="setOrgMode('ALL')"
          >
            全院
          </button>
          <button
            type="button"
            role="tab"
            class="org-seg-btn"
            :class="{ active: orgMode === 'DEPT' }"
            :aria-selected="orgMode === 'DEPT'"
            @click="setOrgMode('DEPT')"
          >
            科室
          </button>
          <button
            type="button"
            role="tab"
            class="org-seg-btn"
            :class="{ active: orgMode === 'WARD' }"
            :aria-selected="orgMode === 'WARD'"
            @click="setOrgMode('WARD')"
          >
            病区
          </button>
        </div>
        <NSelect
          v-if="orgMode === 'DEPT'"
          v-model:value="filterDeptCode"
          :options="deptOptions"
          filterable
          clearable
          placeholder="选择科室"
          style="width: 160px"
          size="small"
        />
        <NSelect
          v-if="orgMode === 'WARD'"
          v-model:value="filterWardCode"
          :options="wardOptions"
          filterable
          clearable
          placeholder="选择病区"
          style="width: 160px"
          size="small"
        />
      </div>
      <div class="adverse-toolbar-right">
        <NSelect
          v-model:value="filterKind"
          :options="kindOptions"
          clearable
          placeholder="已发生/隐患"
          style="width: 130px"
          size="small"
          @update:value="load"
        />
        <NSelect
          v-model:value="filterType"
          :options="typeOptions"
          clearable
          placeholder="类型"
          style="width: 140px"
          size="small"
          @update:value="load"
        />
        <NSelect
          v-model:value="filterStatus"
          :options="statusOptions"
          clearable
          placeholder="状态"
          style="width: 130px"
          size="small"
          @update:value="load"
        />
        <NButton size="small" :loading="loading" @click="load">刷新</NButton>
      </div>
    </div>

    <div class="adverse-body">
      <div class="table-host">
        <NDataTable
          :loading="loading"
          :columns="columns"
          :data="rows"
          :row-key="(r: AdverseEvent) => r.id"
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
.adverse-page {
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

.adverse-toolbar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 48px;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-surface);
  padding: 0 16px;
  flex-wrap: wrap;
}

.adverse-toolbar-left {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  min-width: 0;
}

.adverse-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--color-text);
  flex-shrink: 0;
}

.org-seg {
  display: inline-flex;
  padding: 3px;
  border-radius: 8px;
  background: var(--mix-color-text-6-color-surface);
  gap: 2px;
}

.org-seg-btn {
  border: none;
  background: transparent;
  padding: 4px 12px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-text-muted);
  cursor: pointer;
  line-height: 1.4;
}

.org-seg-btn.active {
  background: var(--color-surface);
  color: var(--color-primary);
  box-shadow: 0 0 0 1px rgba(var(--color-primary-rgb), 0.28);
}

.adverse-toolbar-right {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-left: auto;
  flex-wrap: wrap;
}

.adverse-body {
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
