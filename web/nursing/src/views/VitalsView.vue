<script setup lang="ts">
import { computed, inject, onMounted, onUnmounted, provide, ref, watch, type Ref } from 'vue'
import { useRoute } from 'vue-router'
import { NEmpty, NSpin, useMessage } from 'naive-ui'
import {
  type VitalDayItem,
  type VitalSignItem,
} from '../api/vitals'
import { useWorkingWard } from '../composables/useWorkingWard'
import { usePublicBranding } from '../composables/usePublicBranding'
import type { BedPatient } from '../types/bed'
import { onRealtimeEvent } from '../api/realtime'
import {
  TIME_SLOTS,
  mergeDraftIntoChartData,
  weekApiToChartData,
} from '../sheet/tempChartHost'
import NurseLoading from '../components/NurseLoading.vue'
import VoiceInputModal from '../components/voice/VoiceInputModal.vue'
import { useVitalVoice } from '../components/voice/vital/useVitalVoice'
import {
  ENTRY_MODE_TO_UI,
  FALLBACK_ENTRY_MODES,
  weightNoteSuggestOptions,
  type TimeMode,
} from './vitals/options'
import { dayChartKey, dayWidget, daySuggestOptions, findDayItemByChartKey } from './vitals/dayItemHelpers'
import { fillDemoVitals as fillDemoVitalsWith, fillDemoDay as fillDemoDayWith } from './vitals/demoFill'
import { useIoPull } from './vitals/useIoPull'
import { useVitalSave } from './vitals/useVitalSave'
import { useVitalDraft, emptySlotForm, emptyDayForm } from './vitals/useVitalDraft'
import { useVitalWeek, businessTodayYmd } from './vitals/useVitalWeek'
import { useVitalSession } from './vitals/useVitalSession'
import { useVitalDayItems } from './vitals/useVitalDayItems'
import { useVitalHistory } from './vitals/useVitalHistory'
import { useVitalChartLive } from './vitals/useVitalChartLive'
import { VitalsContextKey } from './vitals/context'
import VitalChartPanel from './vitals/VitalChartPanel.vue'
import VitalEntrySidebar from './vitals/VitalEntrySidebar.vue'
import VitalHistoryModal from './vitals/VitalHistoryModal.vue'
import VitalIoModal from './vitals/VitalIoModal.vue'
import { hourLabel } from './vitals/format'

const props = withDefaults(
  defineProps<{
    /** 主菜单嵌入时传入；临床页仍读 query.cureNo */
    cureNo?: string | null
    /** 主菜单选中的床头卡病人（入院日等） */
    patient?: BedPatient | null
    emptyHint?: string
    embedded?: boolean
  }>(),
  {
    cureNo: undefined,
    patient: null,
    emptyHint: '请先选择病人',
    embedded: false,
  },
)

const route = useRoute()
const message = useMessage()
const { wardCode, loadWards } = useWorkingWard()
const { configuredHospitalName, ensureLoaded: ensureBranding } = usePublicBranding()
const clinicalPatientInjected = inject<Ref<BedPatient | null>>('clinicalPatient', ref(null))
const clinicalPatient = computed(
  () => props.patient ?? clinicalPatientInjected.value,
)

const cureNo = computed(() => {
  const fromProp = (props.cureNo ?? '').trim()
  if (fromProp) return fromProp
  return String(route.query.cureNo ?? '').trim()
})

const {
  loading,
  weekDto,
  savedChartData,
  layout,
  revision,
  pageIndex,
  lastLoadedPageStart,
  weekDates,
  canPrevPage,
  canNextPage,
  pageOptions,
  goPrevPage,
  goNextPage,
  onPageSelect,
  loadLayout,
  loadWeek,
} = useVitalWeek({
  cureNo,
  clinicalPatient,
  wardCode,
  onLoaded: ({ resetDate }) => {
    applyDefaultEntryMode()
    ensureSelection({ resetDate })
    void hydrateFromSelection()
  },
})

const entryTab = ref<'vitals' | 'day'>('vitals')
const selectedDate = ref<string | null>(null)
const selectedHour = ref<number | null>(null)
const selectedMinute = ref(0)
const freeTimeTs = ref<number | null>(null)
const timeMode = ref<TimeMode>('routine')
const entryModeInitialized = ref(false)
const entryModes = computed(() =>
  weekDto.value?.entryModes?.length ? weekDto.value.entryModes : FALLBACK_ENTRY_MODES,
)
const timeModeOptions = computed(() =>
  entryModes.value.map((m) => ({
    label: m.name,
    value: ENTRY_MODE_TO_UI[String(m.code).trim().toUpperCase()] ?? 'routine',
  })),
)

const slotForm = ref(emptySlotForm())
const dayForm = ref(emptyDayForm())
const dayFormHydratedDate = ref<string | null>(null)
const dayItems = ref<VitalDayItem[]>([])
const signItems = ref<VitalSignItem[]>([])
const extraForm = ref<Record<string, string>>({})

const { livePreview, chartData } = useVitalChartLive({
  weekDto,
  savedChartData,
  weekDates,
  selectedDate,
  selectedHour,
  selectedMinute,
  timeMode,
  slotForm,
  dayForm,
  dayItems,
  hospitalName: configuredHospitalName,
})

const dayOptions = computed(() => {
  const today = businessTodayYmd()
  return (weekDto.value?.days ?? []).map((d) => ({
    label: d.date.slice(5) + (d.hospitalDay != null ? ` · 住院${d.hospitalDay}` : ''),
    value: d.date,
    disabled: d.date > today,
  }))
})

const routineHours = computed(() => [...TIME_SLOTS])
const hourOptions = computed(() => {
  const hours =
    timeMode.value === 'routine'
      ? routineHours.value
      : Array.from({ length: 24 }, (_, h) => h)
  return hours.map((h) => ({ label: hourLabel(h), value: h }))
})

function syncFreeTimeFromClock(hour: number, minute: number) {
  const d = new Date()
  d.setHours(hour, minute, 0, 0)
  freeTimeTs.value = d.getTime()
  selectedHour.value = hour
  selectedMinute.value = minute
}

function onFreeTimePick(v: number | null) {
  freeTimeTs.value = v
  if (v == null) {
    selectedHour.value = null
    selectedMinute.value = 0
    return
  }
  const d = new Date(v)
  selectedHour.value = d.getHours()
  selectedMinute.value = d.getMinutes()
}

const selectedDaySummary = computed(() => {
  const bits: string[] = []
  for (const item of dayItems.value) {
    const key = dayChartKey(item)
    const v = (dayForm.value.values[item.code] || '').trim()
    if (!v) continue
    if (key === 'intake') bits.push(`入 ${v}`)
    else if (key === 'output') bits.push(`出 ${v}`)
  }
  return bits.length ? `${bits.join(' / ')} mL` : ''
})

const weightItem = computed(() => findDayItemByChartKey(dayItems.value, 'weight'))

const {
  pullingAllergy,
  extraItems,
  chartEnabled,
  showIoPull,
  showAllergyPull,
  setDayValue,
  setDayValue1,
  setDayNumber,
  dayNumberOf,
  applyIoSumToDayForm,
  metricBound,
  loadDayItems,
  pullAllergySuggest,
} = useVitalDayItems({ cureNo, dayItems, signItems, dayForm, canEditDay: () => dayEditable.value })

const {
  saving,
  slotEditable,
  dayEditable,
  canSaveSlot,
  canSaveDay,
  showEditLockTip,
  editLockMessage,
  slotGroupCount,
  dayGroupCount,
  onSaveSlot,
  onSaveDay,
} = useVitalSave({
  cureNo,
  selectedDate,
  selectedHour,
  selectedMinute,
  timeMode,
  weekDto,
  slotForm,
  extraForm,
  extraItems,
  dayItems,
  dayForm,
  chartEnabled,
  reload: loadWeek,
})

const {
  historyOpen,
  historyKind,
  historyGroups,
  historyLoading,
  historyQueryDate,
  historyTitle,
  historyEmptyText,
  lastUpdateHint,
  openHistory,
} = useVitalHistory({
  cureNo,
  selectedDate,
  selectedHour,
  entryTab,
  slotGroupCount,
  dayGroupCount,
})

const io = useIoPull({
  cureNo,
  selectedDate,
  canSaveDay,
  editLockMessage,
  applySum: applyIoSumToDayForm,
  afterApply: () => {
    if (!weekDto.value || !selectedDate.value) return
    revision.value += 1
    savedChartData.value = mergeDraftIntoChartData(weekApiToChartData(weekDto.value), {
      weekDates: weekDates.value,
      date: selectedDate.value,
      hour: null,
      slot: {},
      day: dayForm.value,
      dayItems: dayItems.value,
    })
  },
})

const { numOrNull, hydrateSlotForm, hydrateDayFormIfDateChanged } = useVitalDraft({
  weekDto,
  slotForm,
  dayForm,
  dayFormHydratedDate,
  extraForm,
})

const {
  voiceShow,
  voiceFields,
  voiceCurrentValues,
  voiceApplying,
  voiceLabel,
  openVoice: openVitalVoice,
  onVoiceConfirm: onVitalVoiceConfirm,
  clearVoice: clearVitalVoice,
} = useVitalVoice({
  signItems,
  dayItems,
  slotForm,
  extraForm,
  dayForm,
  slotEditable,
  dayEditable,
  editLockMessage,
  chartEnabled,
  dayWidget,
  setDayValue,
})

const { applyDefaultEntryMode, ensureSelection, hydrateFromSelection, applyHistoryGroup } =
  useVitalSession({
    cureNo,
    weekDto,
    timeModeOptions,
    entryModeInitialized,
    timeMode,
    routineHours,
    selectedDate,
    selectedHour,
    selectedMinute,
    freeTimeTs,
    slotForm,
    extraForm,
    dayForm,
    entryTab,
    historyKind,
    historyOpen,
    syncFreeTimeFromClock,
    hydrateSlotForm,
    hydrateDayFormIfDateChanged,
  })

const isDev = import.meta.env.DEV

function demoContext() {
  return {
    isDev,
    chartEnabled,
    metricBound,
    extraItems: extraItems.value,
    dayItems: dayItems.value,
    slotForm,
    extraForm,
    dayForm,
    notify: message,
  }
}

function fillDemoVitals() {
  fillDemoVitalsWith(demoContext())
}

function fillDemoDay() {
  fillDemoDayWith(demoContext())
}

function onClearEntry() {
  if (entryTab.value === 'vitals') {
    slotForm.value = emptySlotForm()
  } else {
    dayForm.value = emptyDayForm()
  }
}

async function reloadAll() {
  await loadLayout()
  await loadWeek()
}

onMounted(async () => {
  try {
    await loadWards()
  } catch {
    /* 无病区仍可用内置布局 */
  }
  await ensureBranding()
  await loadDayItems()
  await reloadAll()
})

watch(cureNo, () => {
  lastLoadedPageStart.value = null
  selectedDate.value = null
  pageIndex.value = 0
  entryModeInitialized.value = false
  void loadWeek({ resetDate: true })
})
watch(wardCode, () => void reloadAll())

const stopRealtime = onRealtimeEvent((e) => {
  if (e.type !== 'VITAL_CHANGED') return
  if (!cureNo.value) return
  const evCure = (e.cureNo ?? '').trim()
  if (evCure && evCure.toUpperCase() !== cureNo.value.toUpperCase()) return
  void loadWeek()
})
onUnmounted(() => stopRealtime())
watch(timeMode, () => {
  ensureSelection()
  void hydrateFromSelection()
})
watch([selectedDate, selectedHour, selectedMinute], () => {
  void hydrateFromSelection()
})
watch(configuredHospitalName, () => {
  revision.value++
})
watch(
  [livePreview, slotForm, dayForm, selectedDate, selectedHour, selectedMinute, savedChartData],
  () => {
    revision.value++
  },
  { deep: true },
)

provide(VitalsContextKey, {
  cureNo,
  selectedDate,
  selectedHour,
  freeTimeTs,
  timeMode,
  timeModeOptions,
  hourOptions,
  onFreeTimePick,
  slotForm,
  extraForm,
  extraItems,
  chartEnabled,
  numOrNull,
  slotEditable,
  openHistory,
  isDev,
  fillDemoVitals,
  editLockMessage,
  dayEditable,
  selectedDaySummary,
  dayItems,
  dayForm,
  weightItem,
  weightNoteSuggestOptions,
  showIoPull,
  pullingIo: io.pullingIo,
  openIoPullModal: io.openIoPullModal,
  showAllergyPull,
  pullingAllergy,
  pullAllergySuggest,
  fillDemoDay,
  dayWidget,
  dayChartKey,
  dayNumberOf,
  daySuggestOptions,
  setDayValue,
  setDayValue1,
  setDayNumber,
  metricBound,
  openVitalVoice,
  chartData,
  layout,
  revision,
})
</script>

<template>
  <div class="page page-fill vitals-page" :class="{ embedded }">
    <div v-if="!cureNo" class="empty"><NEmpty :description="emptyHint" /></div>
    <NSpin v-else :show="loading" class="vitals-spin" :rotate="false" :size="72">
      <template #icon><NurseLoading :size="72" text="" bare /></template>
      <template #description>加载中…</template>
      <div class="vitals-shell">
        <VitalChartPanel />
        <VitalEntrySidebar
          :loading="loading"
          :can-prev-page="canPrevPage"
          :can-next-page="canNextPage"
          :page-index="pageIndex"
          :page-options="pageOptions"
          :day-options="dayOptions"
          v-model:live-preview="livePreview"
          v-model:selected-date="selectedDate"
          v-model:entry-tab="entryTab"
          :show-edit-lock-tip="showEditLockTip"
          :edit-lock-message="editLockMessage"
          :saving="saving"
          :can-save-slot="canSaveSlot"
          :can-save-day="canSaveDay"
          :last-update-hint="lastUpdateHint"
          @go-prev-page="goPrevPage"
          @go-next-page="goNextPage"
          @page-select="onPageSelect"
          @clear-entry="onClearEntry"
          @save-slot="onSaveSlot"
          @save-day="onSaveDay"
        />
      </div>
    </NSpin>

    <VitalHistoryModal
      v-model:show="historyOpen"
      :title="historyTitle"
      :query-date="historyQueryDate"
      :kind="historyKind"
      :groups="historyGroups"
      :loading="historyLoading"
      :empty-text="historyEmptyText"
      @pick="applyHistoryGroup"
    />

    <VitalIoModal :io="io" />

    <VoiceInputModal
      v-model:show="voiceShow"
      :fields="voiceFields"
      :current-values="voiceCurrentValues"
      :row-label="voiceLabel"
      :applying="voiceApplying"
      @confirm="onVitalVoiceConfirm"
      @cancel="clearVitalVoice"
    />
  </div>
</template>

<style scoped>
.vitals-page {
  display: flex;
  flex-direction: column;
  min-height: 0;
  height: 100%;
  padding: 10px;
  background: var(--color-page);
  border: 1px solid var(--color-border);
  border-radius: 10px;
  color: var(--color-text);
  overflow: hidden;
}
.vitals-page.embedded {
  border: none;
  border-radius: 0;
  background: transparent;
  padding: 8px;
}
.vitals-spin {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.vitals-spin :deep(.n-spin-content) {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  height: 100%;
}
.vitals-shell {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) clamp(340px, 27vw, 500px);
  gap: 10px;
}
</style>
