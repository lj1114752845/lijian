<script setup lang="ts">
import { computed, h, onMounted, onUnmounted, ref, watch } from 'vue'
import { NButton, NDataTable, NEmpty, NIcon, NSpin, NSpace, useMessage } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import { listBedPatients } from '../api/bed'
import { ApiError } from '../api/http'
import { onRealtimeEvent } from '../api/realtime'
import { realtimeEventMatchesWard } from '../composables/useRealtimeReload'
import BedCard from '../components/BedCard.vue'
import { formatDay, injectBoardFilters } from '../composables/useBoardFilters'
import { useBedCardLayout } from '../composables/useBedCardLayout'
import { injectSession } from '../composables/useSession'
import { injectViewport } from '../composables/useViewport'
import { useWorkingWard } from '../composables/useWorkingWard'
import { useNurseLevelColors } from '../composables/useNurseLevelColors'
import {
  filterHoverActionsByPermission,
  openPatientClinical,
  resolveHoverActions,
} from '../data/bedActions'
import type { BedPatient } from '../types/bed'
import NurseLoading from '../components/NurseLoading.vue'

const { resolveNurseLevelBg, resolveNurseLevelFg, resolveNurseLevelName } = useNurseLevelColors()

const filters = injectBoardFilters()
const { session } = injectSession()
const { layout: bedLayout, loadFromServer } = useBedCardLayout()
const { wardCode, wardMatchKeys, wardName, loadWards } = useWorkingWard()

const message = useMessage()
const viewport = injectViewport()
const viewMode = computed(() => filters.viewMode.value)
const tableSize = viewport.tableSize
const boardStyle = computed(() => ({
  gridTemplateColumns: `repeat(auto-fill, ${bedLayout.value.width}px)`,
}))

const loading = ref(false)
const allPatients = ref<BedPatient[]>([])
/** 丢弃过期的并发 loadPatients 结果 */
let loadPatientsSeq = 0

async function loadPatients() {
  const seq = ++loadPatientsSeq
  const code = wardCode.value
  if (!code) {
    if (seq === loadPatientsSeq) allPatients.value = []
    return
  }
  const mode = filters.stayStatus.value === 'recent_out' ? 'recent_out' : 'in'
  let outFrom: string | null = null
  let outTo: string | null = null
  if (mode === 'recent_out') {
    const range = filters.dischargedRange.value
    if (!range || range.length !== 2) {
      if (seq === loadPatientsSeq) allPatients.value = []
      return
    }
    outFrom = formatDay(range[0])
    outTo = formatDay(range[1])
  }
  loading.value = true
  try {
    const rows = await listBedPatients(code, null, { mode, outFrom, outTo })
    if (seq !== loadPatientsSeq) return
    allPatients.value = rows
  } catch (e) {
    if (seq !== loadPatientsSeq) return
    allPatients.value = []
    message.error(e instanceof ApiError ? e.message : '加载床位卡失败')
  } finally {
    if (seq === loadPatientsSeq) loading.value = false
  }
}

onMounted(() => {
  void loadWards()
})

watch(
  wardCode,
  () => {
    void loadFromServer(wardCode.value)
    void loadPatients()
  },
  { immediate: true },
)

watch(
  () => filters.refreshKey.value,
  () => {
    void loadPatients()
  },
)

watch(
  [() => filters.stayStatus.value, () => filters.dischargedRange.value],
  () => {
    void loadPatients()
  },
)

const stopRealtime = onRealtimeEvent((e) => {
  if (e.type !== 'PATIENT_CHANGED') return
  if (!realtimeEventMatchesWard(e.wardCode, wardMatchKeys.value)) return
  void loadPatients()
})
onUnmounted(() => stopRealtime())

const myEmpNo = computed(() => session.value?.user.empNo?.trim() || '')

/** 当前登录人是否为该病人的管辖医生或责任护士（按工号匹配） */
function isMyCharge(item: BedPatient, empNo: string): boolean {
  if (!empNo) return false
  return (
    item.doctors.some((d) => d.empNo === empNo) || item.nurses.some((n) => n.empNo === empNo)
  )
}

/** 顶栏工作病区：匹配 his_code / sys code */
function matchesWorkingWard(item: BedPatient): boolean {
  const keys = wardMatchKeys.value
  if (!keys.size) return false
  const wid = item.wardId?.trim()
  if (!wid) return false
  return keys.has(wid)
}

function matchesCommonFilters(item: BedPatient): boolean {
  if (!matchesWorkingWard(item)) return false
  const keyword = filters.keyword.value.trim().toLowerCase()
  if (!keyword) return true
  return [item.bedNo, item.name, item.cureNo, item.diagnosis, item.careLevel].some((field) =>
    field.toLowerCase().includes(keyword),
  )
}

function matchesFooterTab(item: BedPatient, tab: string, empNo: string): boolean {
  if (tab === 'mine') return isMyCharge(item, empNo)
  return true
}

watch(
  [allPatients, myEmpNo, wardCode, wardMatchKeys, () => filters.keyword.value],
  () => {
    const empNo = myEmpNo.value
    const base = allPatients.value.filter((item) => matchesCommonFilters(item))
    filters.tabCounts.value = {
      all: base.length,
      mine: base.filter((item) => matchesFooterTab(item, 'mine', empNo)).length,
    }
  },
  { immediate: true },
)

const patients = computed(() => {
  // 显式依赖工作病区，避免过滤未刷新
  void wardCode.value
  void wardMatchKeys.value
  const tab = filters.footerTab.value
  const empNo = myEmpNo.value
  return allPatients.value.filter(
    (item) => matchesCommonFilters(item) && matchesFooterTab(item, tab, empNo),
  )
})

const emptyDescription = computed(() => {
  if (!wardCode.value) return '请先在顶栏选择科室或病区'
  if (filters.stayStatus.value === 'recent_out') {
    return `「${wardName.value || wardCode.value}」该区间内暂无出院患者`
  }
  return `「${wardName.value || wardCode.value}」暂无匹配患者`
})

function rowKey(row: BedPatient) {
  return row.id
}

function staffNames(row: BedPatient, role: 'doctors' | 'nurses'): string {
  const list = row[role]
  if (!list.length) return '—'
  return list.map((s) => s.name).join('、')
}

const boardActions = computed(() =>
  filterHoverActionsByPermission(
    resolveHoverActions(bedLayout.value.hoverActions),
    session.value?.user.permissions,
    session.value?.user.reserved,
  ),
)

function runBoardAction(row: BedPatient, key: string) {
  const action = boardActions.value.find((a) => a.key === key)
  if (!action) {
    message.warning('没有该操作权限')
    return
  }
  const cureNo = row.cureNo?.trim()
  if (!cureNo) {
    message.warning('该病人缺少诊疗号，无法打开')
    return
  }
  openPatientClinical(cureNo, action.path)
}

const columns = computed<DataTableColumns<BedPatient>>(() => [
  { title: '床号', key: 'bedNo', width: 80 },
  {
    title: '姓名',
    key: 'name',
    width: 120,
    render(row) {
      return h(
        'span',
        {
          style: {
            color: `var(--name-${row.gender})`,
            fontWeight: 600,
          },
        },
        row.name,
      )
    },
  },
  { title: '年龄', key: 'age', width: 90 },
  { title: '诊疗号', key: 'cureNo', width: 120 },
  { title: '诊断', key: 'diagnosis', ellipsis: { tooltip: true } },
  {
    title: '护理等级',
    key: 'careLevel',
    width: 90,
    render: (row) => {
      const key = row.careLevelCode || row.careLevel
      if (!key) return '—'
      const label = resolveNurseLevelName(row.careLevelCode, row.careLevel)
      return h(
        'span',
        {
          style: {
            display: 'inline-flex',
            alignItems: 'center',
            justifyContent: 'center',
            minWidth: '22px',
            height: '20px',
            padding: '0 6px',
            borderRadius: '4px',
            fontSize: '12px',
            fontWeight: '700',
            background: resolveNurseLevelBg(key),
            color: resolveNurseLevelFg(key),
          },
        },
        label,
      )
    },
  },
  {
    title: '管辖医生',
    key: 'doctors',
    width: 110,
    render: (row) => staffNames(row, 'doctors'),
  },
  {
    title: '责任护士',
    key: 'nurses',
    width: 110,
    render: (row) => staffNames(row, 'nurses'),
  },
  { title: '入院日期', key: 'admitDate', width: 120 },
  {
    title: '操作',
    key: 'actions',
    width: Math.max(160, boardActions.value.length * 72),
    render(row) {
      return h(
        NSpace,
        { size: 8 },
        () =>
          boardActions.value.map((item) =>
            h(
              NButton,
              {
                text: true,
                size: 'small',
                onClick: () => runBoardAction(row, item.key),
              },
              {
                icon: () => h(NIcon, { color: item.color, component: item.icon }),
                default: () => item.label,
              },
            ),
          ),
      )
    },
  },
])
</script>

<template>
  <NSpin :show="loading" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
    <NEmpty v-if="!loading && patients.length === 0" :description="emptyDescription" class="empty" />

    <section v-else-if="viewMode === 'grid' && patients.length > 0" class="board" :style="boardStyle">
      <BedCard v-for="patient in patients" :key="patient.id" :patient="patient" />
    </section>

    <NDataTable
      v-else-if="viewMode === 'list' && patients.length > 0"
      :size="tableSize"
      :columns="columns"
      :data="patients"
      :bordered="false"
      :single-line="false"
      :row-key="rowKey"
      class="table"
    />
  </NSpin>
</template>

<style scoped>
.board {
  display: grid;
  width: 100%;
  height: auto;
  align-items: start;
  align-content: start;
  justify-content: center;
  column-gap: var(--board-col-gap);
  row-gap: var(--board-row-gap);
}

.empty {
  padding: 96px 0;
  background: var(--color-surface);
  border-radius: 14px;
  box-shadow: 0 10px 28px var(--card-shadow);
}

.table {
  background: var(--color-surface);
  border-radius: 14px;
  padding: 8px;
  box-shadow: 0 10px 28px var(--card-shadow);
}
</style>
