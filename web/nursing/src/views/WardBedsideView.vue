<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NButton, NEmpty, NScrollbar, NSelect, NSpin, NSwitch } from 'naive-ui'
import { listBedPatients } from '../api/bed'
import { getBedsideTimeline, type TimelineItem } from '../api/timeline'
import { onRealtimeEvent } from '../api/realtime'
import { listMedWorks } from '../api/medWorks'
import { listInfusionWorks } from '../api/infusionWorks'
import { listSkinWorks } from '../api/skinWorks'
import { listLabWorks } from '../api/labWorks'
import { listCareOpWorks } from '../api/careOpWorks'
import { useWorkingWard } from '../composables/useWorkingWard'
import { useRealtimeReload } from '../composables/useRealtimeReload'
import { formatPatientLabel } from '../utils/format'
import {
  STATUS_TABS,
  TYPE_OPTIONS,
  buildBedsideRows,
  parseStatusQuery,
  parseTypeQuery,
  type BedsideCategory,
  type BedsideRow,
  type StatusFilter,
} from '../utils/bedsideRows'
import type { BedsideStatusBucket } from '../utils/bedsideWorkLabels'
import TimelineGrid from '../components/TimelineGrid.vue'
import BedsideWorkDetailModal from '../components/BedsideWorkDetailModal.vue'
import NurseLoading from '../components/NurseLoading.vue'

type StatusBucket = BedsideStatusBucket

const route = useRoute()
const router = useRouter()
const { wardCode, loadWards } = useWorkingWard()

const loading = ref(false)
const error = ref('')
const rows = ref<BedsideRow[]>([])
const patientByCure = ref<Map<string, { bedNo?: string; name?: string }>>(new Map())
const statusFilter = ref<StatusFilter>('pending')
const typeFilter = ref<'' | BedsideCategory>('')
const cureNos = ref<string[]>([])
/** 与护理任务一致：默认仅看自己管辖病人 */
const myPatientsOnly = ref(true)

/** 列表 / 时间轴切换（默认列表）；时间轴只展示有作业的整点小时列，只读视图 */
const viewMode = ref<'list' | 'timeline'>('list')
const timelineStartTime = ref('')
const timelineItems = ref<TimelineItem[]>([])
const timelineLoading = ref(false)

/** 待执行角标：切到「已完成」时仍保留上次待执行数量 */
const pendingBadge = ref(0)

/** 只读详情：已执行/已取消作业也可查看流程与执行人 */
const detailShow = ref(false)
const detailWorkId = ref('')
const detailPatientLabel = ref('')

function patientLabelOf(cureNo: string): string {
  const p = patientByCure.value.get(cureNo)
  return String(formatPatientLabel(p?.bedNo, p?.name, cureNo) || cureNo)
}

function openDetail(row: BedsideRow) {
  detailWorkId.value = row.workId
  detailPatientLabel.value = patientLabelOf(row.cureNo)
  detailShow.value = true
}

/** 病人下拉：病区全部在床病人，按床号排序，列表与时间轴共用 */
const patientOptions = computed(() => {
  const opts = [...patientByCure.value.entries()].map(([cureNo, p]) => ({
    value: cureNo,
    label: String(formatPatientLabel(p.bedNo, p.name, cureNo) || cureNo),
    bedNo: (p.bedNo ?? '').trim(),
  }))
  opts.sort((a, b) => a.bedNo.localeCompare(b.bedNo, 'zh', { numeric: true }))
  return opts.map(({ value, label }) => ({ value, label }))
})

const visible = computed(() => {
  let list =
    statusFilter.value === 'all'
      ? rows.value
      : rows.value.filter((r) => r.bucket === statusFilter.value)
  if (typeFilter.value) list = list.filter((r) => r.category === typeFilter.value)
  if (cureNos.value.length > 0) list = list.filter((r) => cureNos.value.includes(r.cureNo))
  return list
})

/** 待执行角标：由服务端筛选后的当前范围计算 */
function refreshPendingBadge() {
  pendingBadge.value = rows.value.filter((r) => r.bucket === 'pending').length
}

function syncQuery() {
  const q = { ...route.query } as Record<string, string | string[] | undefined>
  if (typeFilter.value) q.type = typeFilter.value.toLowerCase()
  else delete q.type
  if (statusFilter.value === 'done') q.status = 'done'
  else if (statusFilter.value === 'cancelled') q.status = 'cancelled'
  else if (statusFilter.value === 'all') q.status = 'all'
  else delete q.status
  void router.replace({ path: route.path, query: q })
}

function setStatus(next: StatusFilter) {
  statusFilter.value = next
  syncQuery()
  void load()
}

function onTypeChange(next: '' | BedsideCategory | null) {
  typeFilter.value = next ?? ''
  syncQuery()
}

async function requestWorksByStatus(status: string) {
  const mine = myPatientsOnly.value
  const [meds, infusions, skins, labs, careOps] = await Promise.all([
    listMedWorks({ wardCode: wardCode.value, status, myPatients: mine }),
    listInfusionWorks({ wardCode: wardCode.value, status, myPatients: mine }),
    listSkinWorks({ wardCode: wardCode.value, status, myPatients: mine }),
    listLabWorks({ wardCode: wardCode.value, status, myPatients: mine }),
    listCareOpWorks({ wardCode: wardCode.value, status, myPatients: mine }),
  ])
  return { meds, infusions, skins, labs, careOps }
}

type WorksPack = Awaited<ReturnType<typeof requestWorksByStatus>>
type BedList = Awaited<ReturnType<typeof listBedPatients>>

/** 同参数并发只发一次；beds 另按病区缓存，实时病人变更时失效。 */
const worksInFlight = new Map<string, Promise<WorksPack>>()
const bedsCache = new Map<string, BedList>()
const bedsInFlight = new Map<string, Promise<BedList>>()

function fetchWorksByStatus(status: string): Promise<WorksPack> {
  const key = `${wardCode.value}|${status}|${myPatientsOnly.value}`
  const flying = worksInFlight.get(key)
  if (flying) return flying
  const promise = requestWorksByStatus(status).finally(() => worksInFlight.delete(key))
  worksInFlight.set(key, promise)
  return promise
}

function fetchBeds(ward: string): Promise<BedList> {
  const cached = bedsCache.get(ward)
  if (cached) return Promise.resolve(cached)
  const flying = bedsInFlight.get(ward)
  if (flying) return flying
  const promise = listBedPatients(ward)
    .then((beds) => {
      bedsCache.set(ward, beds)
      return beds
    })
    .finally(() => bedsInFlight.delete(ward))
  bedsInFlight.set(ward, promise)
  return promise
}

const stopBedsRealtime = onRealtimeEvent((e) => {
  if (e.type === 'PATIENT_CHANGED') bedsCache.clear()
})
onUnmounted(stopBedsRealtime)

let loadSeq = 0

async function load() {
  const seq = ++loadSeq
  error.value = ''
  if (!wardCode.value) {
    if (seq === loadSeq) {
      rows.value = []
      patientByCure.value = new Map()
    }
    return
  }
  loading.value = true
  try {
    const bucket = statusFilter.value
    const beds = await fetchBeds(wardCode.value)
    if (seq !== loadSeq) return
    const map = new Map<string, { bedNo?: string; name?: string }>()
    for (const b of beds) {
      const c = (b.cureNo ?? '').trim()
      if (!c) continue
      map.set(c, { bedNo: b.bedNo, name: b.name })
    }
    const labelOf = (cure: string) =>
      formatPatientLabel(map.get(cure)?.bedNo, map.get(cure)?.name, cure) || cure || '—'

    const toRows = (pack: WorksPack, statusBucket: StatusBucket) =>
      buildBedsideRows({
        meds: pack.meds,
        infusions: pack.infusions,
        skins: pack.skins,
        labs: pack.labs,
        careOps: pack.careOps,
        beds: map,
        bucket: statusBucket,
        patientLabel: labelOf,
      })

    let nextRows: BedsideRow[]
    if (bucket === 'all') {
      const [pendingPack, donePack, cancelledPack] = await Promise.all([
        fetchWorksByStatus('PENDING'),
        fetchWorksByStatus('DONE'),
        fetchWorksByStatus('CANCELLED'),
      ])
      // buildBedsideRows 已按桶内规则排序；三桶按 未执行→已执行→取消 拼接即为最终顺序
      nextRows = [
        ...toRows(pendingPack, 'pending'),
        ...toRows(donePack, 'done'),
        ...toRows(cancelledPack, 'cancelled'),
      ]
    } else if (bucket === 'pending') {
      nextRows = toRows(await fetchWorksByStatus('PENDING'), 'pending')
    } else if (bucket === 'cancelled') {
      nextRows = toRows(await fetchWorksByStatus('CANCELLED'), 'cancelled')
    } else {
      nextRows = toRows(await fetchWorksByStatus('DONE'), 'done')
    }
    if (seq !== loadSeq) return
    patientByCure.value = map
    rows.value = nextRows
    refreshPendingBadge()
    error.value = ''
  } catch (e) {
    if (seq !== loadSeq) return
    rows.value = []
    pendingBadge.value = 0
    error.value = e instanceof Error ? e.message : '加载失败'
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

let timelineSeq = 0

async function loadTimeline() {
  const seq = ++timelineSeq
  error.value = ''
  if (!wardCode.value) {
    if (seq === timelineSeq) timelineItems.value = []
    return
  }
  timelineLoading.value = true
  try {
    const res = await getBedsideTimeline({
      wardCode: wardCode.value,
      cureNos: cureNos.value,
      myPatients: myPatientsOnly.value || undefined,
    })
    if (seq !== timelineSeq) return
    timelineStartTime.value = res.startTime
    timelineItems.value = res.items
    error.value = ''
  } catch (e) {
    if (seq !== timelineSeq) return
    timelineItems.value = []
    error.value = e instanceof Error ? e.message : '加载时间轴失败'
  } finally {
    if (seq === timelineSeq) timelineLoading.value = false
  }
}

/** 刷新按钮与实时事件：只刷新当前视图。 */
function refresh() {
  return viewMode.value === 'timeline' ? loadTimeline() : load()
}

onMounted(async () => {
  typeFilter.value = parseTypeQuery(route.query.type)
  statusFilter.value = parseStatusQuery(route.query.status)
  await loadWards()
  await load()
})
useRealtimeReload(refresh, {
  types: ['TASK_CHANGED', 'PATIENT_CHANGED'],
  wardCode,
})
watch(wardCode, () => {
  cureNos.value = []
  timelineItems.value = []
  void load()
  if (viewMode.value === 'timeline') void loadTimeline()
})
watch(myPatientsOnly, () => {
  cureNos.value = []
  void load()
  if (viewMode.value === 'timeline') void loadTimeline()
})
watch(viewMode, (mode) => {
  // 切回列表时补拉一次，避免时间轴期间实时变更让列表过期
  if (mode === 'timeline') void loadTimeline()
  else void load()
})
watch(cureNos, () => {
  if (viewMode.value === 'timeline') void loadTimeline()
})
watch(
  () => [route.query.type, route.query.status] as const,
  ([t, s]) => {
    const nextType = parseTypeQuery(t)
    const nextStatus = parseStatusQuery(s)
    if (nextType === typeFilter.value && nextStatus === statusFilter.value) return
    typeFilter.value = nextType
    statusFilter.value = nextStatus
    // 浏览器前进/后退换了桶：必须重拉，否则列表仍是旧桶数据
    void refresh()
  },
)
</script>

<template>
  <div class="tasks-page">
    <div class="tasks-toolbar">
      <div v-if="viewMode === 'list'" class="tasks-tabs" role="tablist">
        <button
          v-for="tab in STATUS_TABS"
          :key="tab.key"
          type="button"
          role="tab"
          class="tasks-tab"
          :class="{ active: statusFilter === tab.key }"
          :aria-selected="statusFilter === tab.key"
          @click="setStatus(tab.key)"
        >
          {{ tab.label }}
          <span v-if="tab.key === 'pending' && pendingBadge > 0" class="tasks-tab-badge">
            {{ pendingBadge > 99 ? '99+' : pendingBadge }}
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
            :value="typeFilter"
            :options="TYPE_OPTIONS"
            style="width: 128px"
            size="small"
            @update:value="onTypeChange"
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
            <div v-if="!visible.length" class="pane-empty">
              <NEmpty
                :description="
                  statusFilter === 'pending'
                    ? '暂无未执行床旁作业'
                    : statusFilter === 'cancelled'
                      ? '暂无已取消/作废床旁作业'
                      : statusFilter === 'all'
                        ? '暂无床旁作业'
                        : '暂无已执行床旁作业'
                "
              />
            </div>
            <div v-else class="sheet">
              <article v-for="row in visible" :key="row.key" class="row">
                <div class="main">
                  <div class="head">
                    <span class="cat">{{ row.categoryLabel }}</span>
                    <span class="title">{{ row.title }}</span>
                    <span class="status-chip">{{ row.statusLabel }}</span>
                    <span v-if="row.overdue" class="overdue-chip">{{ row.overdue }}</span>
                  </div>
                  <div class="meta">{{ row.meta }}</div>
                </div>
                <div class="act">
                  <NButton size="tiny" quaternary type="primary" @click="openDetail(row)">查看</NButton>
                  <span class="act-hint muted">
                    {{ row.pending ? '执行请至 PDA' : row.bucket === 'cancelled' ? row.statusLabel : '已执行' }}
                  </span>
                </div>
              </article>
            </div>
          </NScrollbar>
        </div>
      </NSpin>
      <NSpin v-else :show="timelineLoading" class="tasks-spin" :rotate="false" :size="72">
        <template #icon><NurseLoading :size="72" text="" bare /></template>
        <template #description>加载中…</template>
        <div class="timeline-host">
          <TimelineGrid mode="bedside" :start-time="timelineStartTime" :items="timelineItems" />
        </div>
      </NSpin>
    </div>

    <BedsideWorkDetailModal
      v-model:show="detailShow"
      :work-id="detailWorkId"
      :patient-label="detailPatientLabel"
    />
  </div>
</template>

<style scoped src="../styles/tasks-shell.css"></style>

<style scoped>
.sheet {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 10px 12px 16px;
}

.row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 110px;
  gap: 10px;
  align-items: center;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  padding: 10px 12px;
  background: var(--color-surface);
}

.main {
  min-width: 0;
}

.head {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.cat {
  flex: none;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-primary);
}

.title {
  font-size: 14px;
  font-weight: 600;
  overflow-wrap: anywhere;
  min-width: 0;
}

.meta {
  margin-top: 2px;
  font-size: 12px;
  color: var(--color-text-muted);
}

.status-chip {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
  color: var(--color-primary);
  background: var(--mix-color-primary-14-color-surface);
  box-shadow: inset 0 0 0 1px var(--mix-color-primary-36-color-border);
  flex: none;
}

/* 逾期标签：只读展示，后端不改状态 */
.overdue-chip {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
  color: rgb(var(--color-error-rgb));
  background: rgba(var(--color-error-rgb), 0.1);
  box-shadow: inset 0 0 0 1px rgba(var(--color-error-rgb), 0.36);
  white-space: nowrap;
  flex: none;
}

.act {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
  font-size: 12px;
}

.act-hint {
  font-size: 12px;
}

.muted {
  color: var(--color-text-muted);
}
</style>
