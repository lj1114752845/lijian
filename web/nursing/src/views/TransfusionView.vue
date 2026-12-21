<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { NButton, NEmpty, NScrollbar, NSelect, NSpin, NSwitch, useMessage } from 'naive-ui'
import { useWorkingWard } from '../composables/useWorkingWard'
import { injectSession } from '../composables/useSession'
import { listBedPatients, type BedPatientRow } from '../api/bed'
import { formatPatientLabel } from '../utils/format'
import {
  getTransfusionDetail,
  listTransfusions,
  type BloodBagItem,
  type TransfusionDetail,
} from '../api/transfusion'
import NurseLoading from '../components/NurseLoading.vue'
import TransfusionDetailModal from '../components/transfusion/TransfusionDetailModal.vue'
import TransfusionGroupList from '../components/transfusion/TransfusionGroupList.vue'
import { STAGE_OPTIONS, buildBagGroups } from '../utils/transfusionLabels'

const message = useMessage()
const { wardCode, loadWards } = useWorkingWard()
const { session } = injectSession()

const loading = ref(false)
const rows = ref<BloodBagItem[]>([])
const stageFilter = ref('')
const patientFilter = ref('')
/** 与床旁执行一致：默认仅看自己管辖病人（责护=本人；无责护兜底可见） */
const myPatientsOnly = ref(true)
const bedPatients = ref<BedPatientRow[]>([])
const detailLoading = ref(false)
const detail = ref<TransfusionDetail | null>(null)
const showDetail = ref(false)
/** 当前查看的血袋：详情按袋展示流程/核对/事件。 */
const selectedBagId = ref('')

/** 病人筛选只取当前病区在院病人（/beds 默认 mode=in，不包含出院）。 */
const patientOptions = computed(() => {
  const seen = new Set<string>()
  const options = [{ label: '全部病人', value: '' }]
  const empNo = session.value?.user?.empNo?.trim() ?? ''
  for (const p of bedPatients.value) {
    const cureNo = (p.cureNo ?? '').trim()
    if (!cureNo || seen.has(cureNo)) continue
    if (myPatientsOnly.value && p.nurses.length > 0 && !p.nurses.some((n) => n.empNo.trim() === empNo)) {
      continue
    }
    seen.add(cureNo)
    const label = formatPatientLabel(p.bedNo, p.name, cureNo)
    options.push({ label: label || cureNo, value: cureNo })
  }
  return options
})

const visible = computed(() =>
  rows.value.filter((r) => {
    if (stageFilter.value && r.stage !== stageFilter.value) return false
    if (patientFilter.value && (r.cureNo ?? '').trim() !== patientFilter.value) return false
    return true
  }),
)
const pending = computed(() => visible.value.filter((r) => !!r.nextAction))
const groups = computed(() => buildBagGroups(visible.value))
const collapsed = ref<Set<string>>(new Set())

function toggleGroup(id: string) {
  const next = new Set(collapsed.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  collapsed.value = next
}

async function load() {
  if (!wardCode.value) {
    rows.value = []
    return
  }
  loading.value = true
  try {
    rows.value = await listTransfusions({ wardCode: wardCode.value, myPatients: myPatientsOnly.value })
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function loadPatients() {
  if (!wardCode.value) {
    bedPatients.value = []
    patientFilter.value = ''
    return
  }
  try {
    bedPatients.value = await listBedPatients(wardCode.value)
  } catch {
    bedPatients.value = []
  }
}

async function openDetail(row: BloodBagItem) {
  selectedBagId.value = row.id
  detailLoading.value = true
  showDetail.value = true
  detail.value = null
  try {
    detail.value = await getTransfusionDetail(row.transfusionId)
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载详情失败')
  } finally {
    detailLoading.value = false
  }
}

/** NScrollbar 内容层百分比 min-height 解析为 auto：量容器高设 px，空态才能垂直居中 */
const scrollInnerStyle = ref<{ minHeight?: string }>({})
let scrollRo: ResizeObserver | null = null
function attachScrollMeasure() {
  const cont = document.querySelector('.transfusion-page .n-scrollbar-container') as HTMLElement | null
  if (!cont) return
  scrollRo?.disconnect()
  scrollRo = new ResizeObserver(() => {
    scrollInnerStyle.value = { minHeight: `${cont.clientHeight}px` }
  })
  scrollRo.observe(cont)
  scrollInnerStyle.value = { minHeight: `${cont.clientHeight}px` }
}
onMounted(async () => {
  await loadWards()
  await nextTick()
  attachScrollMeasure()
})
onBeforeUnmount(() => scrollRo?.disconnect())
watch(
  wardCode,
  async () => {
    patientFilter.value = ''
    await Promise.all([loadPatients(), load()])
    await nextTick()
    attachScrollMeasure()
  },
  { immediate: true },
)
watch(myPatientsOnly, () => {
  patientFilter.value = ''
  void load()
})
</script>

<template>
  <div class="page transfusion-page">
    <div class="toolbar">
      <div class="toolbar-title">输血</div>
      <div class="right">
        <span class="sub">只读 · 执行请至 PDA · 待执行 {{ pending.length }} 袋 / 当前 {{ visible.length }} 袋</span>
        <span class="scope-toggle">
          <NSwitch v-model:value="myPatientsOnly" size="small" />
          我的管辖
        </span>
        <NSelect v-model:value="stageFilter" :options="STAGE_OPTIONS" size="small" style="width: 132px" />
        <NSelect
          v-model:value="patientFilter"
          :options="patientOptions"
          size="small"
          filterable
          clearable
          placeholder="选择病人"
          style="width: 220px"
        />
        <NButton size="small" :loading="loading" :disabled="!wardCode" @click="load">刷新</NButton>
      </div>
    </div>

    <div class="body">
      <div v-if="!wardCode" class="pane-empty"><NEmpty description="请先在顶栏选择病区" /></div>
      <NSpin v-else :show="loading" class="spin" :rotate="false" :size="72">
        <template #icon><NurseLoading :size="72" text="" bare /></template>
        <template #description>加载中…</template>
        <NScrollbar class="scroll">
          <div class="scroll-inner" :style="scrollInnerStyle">
            <div v-if="!visible.length" class="pane-empty">
              <NEmpty :description="patientFilter ? '该病人暂无输血记录' : '暂无输血记录'" />
            </div>
            <TransfusionGroupList
              v-else
              :groups="groups"
              :collapsed="collapsed"
              @toggle="toggleGroup"
              @detail="openDetail"
            />
          </div>
        </NScrollbar>
      </NSpin>
    </div>

    <TransfusionDetailModal
      v-model:show="showDetail"
      :loading="detailLoading"
      :detail="detail"
      :bag-id="selectedBagId"
    />
  </div>
</template>

<style scoped>
/* 外壳对齐 WardPatientEmbedShell（医嘱页同款）：白底圆角卡 + 48px 标题工具栏 + 满高滚动区 */
.page {
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: var(--color-surface);
  overflow: hidden;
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
  background: var(--color-surface);
}
.toolbar-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--color-text);
}
.sub { margin: 0; font-size: 12px; color: var(--color-text-muted); }
.scope-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--color-text-secondary);
  white-space: nowrap;
}
.right { display: flex; align-items: center; flex-wrap: wrap; justify-content: flex-end; gap: 12px; margin-left: auto; }
.body { flex: 1 1 auto; min-height: 0; display: flex; flex-direction: column; }
.spin { flex: 1 1 auto; min-height: 0; display: flex; flex-direction: column; }
.spin :deep(.n-spin-container),
.spin :deep(.n-spin-content) {
  flex: 1;
  min-height: 0;
  height: 100% !important;
  display: flex;
  flex-direction: column;
}
.scroll { flex: 1; min-height: 0; height: 100%; }
/* NScrollbar 内容层为子组件渲染（scoped :deep 不达）：用本组件包裹层撑满高+flex 列，空态才能垂直居中 */
.scroll-inner {
  display: flex;
  flex-direction: column;
  min-height: 100%;
}
.pane-empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 220px;
  padding: 48px 16px 64px;
  box-sizing: border-box;
}
</style>
