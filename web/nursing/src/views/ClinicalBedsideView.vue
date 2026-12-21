<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { NButton, NEmpty, NScrollbar, NSelect, NSpin, useMessage } from 'naive-ui'
import { listMedWorks } from '../api/medWorks'
import { listInfusionWorks } from '../api/infusionWorks'
import { listSkinWorks } from '../api/skinWorks'
import { listLabWorks } from '../api/labWorks'
import { listCareOpWorks } from '../api/careOpWorks'
import {
  STATUS_TABS,
  TYPE_OPTIONS,
  buildBedsideRows,
  type BedsideCategory,
  type BedsideRow,
  type StatusFilter,
} from '../utils/bedsideRows'
import type { BedsideStatusBucket } from '../utils/bedsideWorkLabels'
import { useRealtimeReload } from '../composables/useRealtimeReload'
import BedsideWorkDetailModal from '../components/BedsideWorkDetailModal.vue'
import NurseLoading from '../components/NurseLoading.vue'

type StatusBucket = BedsideStatusBucket

const message = useMessage()
const route = useRoute()

const cureNo = computed(() => String(route.query.cureNo ?? '').trim())
const loading = ref(false)
const rows = ref<BedsideRow[]>([])
const statusFilter = ref<StatusFilter>('pending')
const typeFilter = ref<'' | BedsideCategory>('')
const pendingBadge = ref(0)

/** 只读详情：病人页不重复展示病人名，弹窗回退诊疗号 */
const detailShow = ref(false)
const detailWorkId = ref('')

function openDetail(row: BedsideRow) {
  detailWorkId.value = row.workId
  detailShow.value = true
}

const visible = computed(() => {
  let list =
    statusFilter.value === 'all'
      ? rows.value
      : rows.value.filter((r) => r.bucket === statusFilter.value)
  if (typeFilter.value) list = list.filter((r) => r.category === typeFilter.value)
  return list
})

function setStatus(next: StatusFilter) {
  statusFilter.value = next
  void load()
}

async function requestWorksByStatus(cure: string, status: string) {
  const [meds, infusions, skins, labs, careOps] = await Promise.all([
    listMedWorks({ cureNo: cure, status }),
    listInfusionWorks({ cureNo: cure, status }),
    listSkinWorks({ cureNo: cure, status }),
    listLabWorks({ cureNo: cure, status }),
    listCareOpWorks({ cureNo: cure, status }),
  ])
  return { meds, infusions, skins, labs, careOps }
}

type WorksPack = Awaited<ReturnType<typeof requestWorksByStatus>>

/** 同参数并发只发一次，避免刷新/实时事件叠加时重复拉数。 */
const worksInFlight = new Map<string, Promise<WorksPack>>()

function fetchWorksByStatus(cure: string, status: string): Promise<WorksPack> {
  const key = `${cure}|${status}`
  const flying = worksInFlight.get(key)
  if (flying) return flying
  const promise = requestWorksByStatus(cure, status).finally(() => worksInFlight.delete(key))
  worksInFlight.set(key, promise)
  return promise
}

/** 单病人页无床号映射：床号/病人标签留空，meta 仍含条码等。 */
function toRows(pack: WorksPack, statusBucket: StatusBucket) {
  return buildBedsideRows({
    meds: pack.meds,
    infusions: pack.infusions,
    skins: pack.skins,
    labs: pack.labs,
    careOps: pack.careOps,
    beds: new Map(),
    bucket: statusBucket,
    patientLabel: () => '',
  })
}

let loadSeq = 0

async function load() {
  const seq = ++loadSeq
  if (!cureNo.value) {
    if (seq === loadSeq) rows.value = []
    return
  }
  loading.value = true
  try {
    const bucket = statusFilter.value
    const cure = cureNo.value
    let nextRows: BedsideRow[]
    if (bucket === 'all') {
      const [pendingPack, donePack, cancelledPack] = await Promise.all([
        fetchWorksByStatus(cure, 'PENDING'),
        fetchWorksByStatus(cure, 'DONE'),
        fetchWorksByStatus(cure, 'CANCELLED'),
      ])
      // buildBedsideRows 已按桶内规则排序；三桶按 未执行→已执行→取消 拼接即为最终顺序
      nextRows = [
        ...toRows(pendingPack, 'pending'),
        ...toRows(donePack, 'done'),
        ...toRows(cancelledPack, 'cancelled'),
      ]
    } else if (bucket === 'pending') {
      nextRows = toRows(await fetchWorksByStatus(cure, 'PENDING'), 'pending')
    } else if (bucket === 'cancelled') {
      nextRows = toRows(await fetchWorksByStatus(cure, 'CANCELLED'), 'cancelled')
    } else {
      nextRows = toRows(await fetchWorksByStatus(cure, 'DONE'), 'done')
    }
    if (seq !== loadSeq) return
    rows.value = nextRows
    pendingBadge.value = rows.value.filter((r) => r.bucket === 'pending').length
  } catch (e) {
    if (seq !== loadSeq) return
    rows.value = []
    pendingBadge.value = 0
    message.error(e instanceof Error ? e.message : '加载失败')
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

onMounted(() => void load())
watch(cureNo, () => void load())
useRealtimeReload(load, {
  types: ['TASK_CHANGED', 'PATIENT_CHANGED'],
  cureNo,
})
</script>

<template>
  <div class="tasks-page">
    <div class="tasks-toolbar">
      <div class="tasks-tabs" role="tablist">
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
        <NSelect v-model:value="typeFilter" :options="TYPE_OPTIONS" style="width: 128px" size="small" />
        <NButton size="small" :loading="loading" :disabled="!cureNo" @click="load">刷新</NButton>
      </div>
    </div>

    <div class="tasks-body">
      <div v-if="!cureNo" class="pane-empty">
        <NEmpty description="请先选择病人" />
      </div>
      <NSpin v-else :show="loading" class="tasks-spin" :rotate="false" :size="72">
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
                  </div>
                  <div class="meta">{{ row.meta || '—' }}</div>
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
    </div>

    <BedsideWorkDetailModal v-model:show="detailShow" :work-id="detailWorkId" />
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
