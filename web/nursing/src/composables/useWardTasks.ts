import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import type { SelectOption } from 'naive-ui'
import { listNurseTasks, type NurseTaskItem } from '../api/nurseTasks'
import { getNurseTaskTimeline, type TimelineItem } from '../api/timeline'
import { listBedPatients } from '../api/bed'
import { useWorkingWard } from './useWorkingWard'
import { useNurseTaskComplete } from './useNurseTaskComplete'
import { useRealtimeReload } from './useRealtimeReload'
import { injectSession } from './useSession'
import {
  matchNurseTaskStatusFilter,
  type NurseTaskStatusFilter,
} from '../utils/nurseTaskStatus'
import { type NurseTaskTypeFilter } from '../utils/nurseTaskType'
import { formatPatientLabel } from '../utils/format'
import type { BedPatient } from '../types/bed'
import { createUiNotice } from '../utils/uiNotice'

/** 根任务页：首屏条数 + 每次「加载更多」增量（非页码分页） */
const LOAD_CHUNK = 30

/** 病区护理任务：巡视/文书/二期临床；质控与床旁执行已抽离。 */
export function useWardTasks() {
  const uiNotice = createUiNotice()
  const { session } = injectSession()
  const myEmpNo = computed(() => session.value?.user.empNo?.trim() || '')
  const { wardCode, wardMatchKeys, loadWards } = useWorkingWard()

  const loading = ref(false)
  const error = ref('')
  const completingId = ref<string | null>(null)
  const tasks = ref<NurseTaskItem[]>([])
  const filter = ref<NurseTaskStatusFilter>('pending')
  const typeFilter = ref<NurseTaskTypeFilter>('all')
  const cureNos = ref<string[]>([])
  const myPatientsOnly = ref(true)
  const shownCount = ref(LOAD_CHUNK)
  const sheetDrawerShow = ref(false)
  const sheetTask = ref<NurseTaskItem | null>(null)
  const sheetPatient = ref<BedPatient | null>(null)
  const careEvidenceModalShow = ref(false)
  const careEvidenceMode = ref<'edit' | 'view'>('edit')
  const qcTask = ref<NurseTaskItem | null>(null)

  /** 列表 / 时间轴切换（默认列表）；时间轴只展示有任务的整点小时列，默认全病区 */
  const viewMode = ref<'list' | 'timeline'>('list')
  const timelineStartTime = ref('')
  const timelineItems = ref<TimelineItem[]>([])
  const timelineLoading = ref(false)

  /** 无需执行任务在 plan_time 到点后自动移出待办：每分钟刷新一次判断基准 */
  const nowMs = ref(Date.now())
  const nowTimer = setInterval(() => {
    nowMs.value = Date.now()
  }, 60_000)
  onUnmounted(() => clearInterval(nowTimer))

  const pendingCount = computed(() =>
    tasks.value
      .filter(matchPatient)
      .filter((t) => matchNurseTaskStatusFilter(t, 'pending', nowMs.value)).length,
  )

  /** 病区在床病人下拉：列表与时间轴共用，与任务是否存在无关 */
  const patientOptions = ref<SelectOption[]>([])

  async function loadWardPatients() {
    if (!wardCode.value) {
      patientOptions.value = []
      return
    }
    try {
      const beds = await listBedPatients(wardCode.value)
      patientOptions.value = beds
        .map((b) => {
          const cureNo = (b.cureNo ?? '').trim()
          return cureNo
            ? { value: cureNo, label: String(formatPatientLabel(b.bedNo, b.name, cureNo)) }
            : null
        })
        .filter((o): o is { value: string; label: string } => o != null)
        .sort((a, b) => a.label.localeCompare(b.label, 'zh', { numeric: true }))
    } catch {
      patientOptions.value = []
    }
  }

  function matchPatient(t: NurseTaskItem) {
    return cureNos.value.length === 0 || cureNos.value.includes(t.cureNo)
  }

  const visible = computed(() => {
    let list = tasks.value.filter(matchPatient)
    list = list.filter((t) => matchNurseTaskStatusFilter(t, filter.value, nowMs.value))
    if (typeFilter.value !== 'all') {
      list = list.filter((t) => (t.taskType ?? '') === typeFilter.value)
    }
    return list
  })

  const shownRows = computed(() => visible.value.slice(0, shownCount.value))
  const hasMore = computed(() => shownCount.value < visible.value.length)

  // 只在真实筛选条件变化时回到首屏条数；nowMs 每分钟变化不应重置分页
  watch(
    () => [filter.value, typeFilter.value, cureNos.value.join(',')],
    () => {
      shownCount.value = LOAD_CHUNK
    },
  )

  function loadMore() {
    shownCount.value = Math.min(shownCount.value + LOAD_CHUNK, visible.value.length)
  }

  let loadSeq = 0

  async function load() {
    const seq = ++loadSeq
    error.value = ''
    if (!wardCode.value) {
      if (seq === loadSeq) tasks.value = []
      return
    }
    loading.value = true
    try {
      const rows = await listNurseTasks({
        wardCode: wardCode.value,
        taskType: typeFilter.value === 'all' ? undefined : typeFilter.value,
        myPatients: myPatientsOnly.value || undefined,
      })
      if (seq !== loadSeq) return
      tasks.value = rows
      shownCount.value = LOAD_CHUNK
    } catch (e) {
      if (seq !== loadSeq) return
      tasks.value = []
      error.value = e instanceof Error ? e.message : '加载任务失败'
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
      const res = await getNurseTaskTimeline({
        wardCode: wardCode.value,
        cureNos: cureNos.value,
        myPatients: myPatientsOnly.value || undefined,
      })
      if (seq !== timelineSeq) return
      timelineStartTime.value = res.startTime
      timelineItems.value = res.items
    } catch (e) {
      if (seq !== timelineSeq) return
      timelineItems.value = []
      error.value = e instanceof Error ? e.message : '加载时间轴失败'
    } finally {
      if (seq === timelineSeq) timelineLoading.value = false
    }
  }

  /** 刷新按钮与实时事件：只刷新当前视图，避免时间轴模式下白拉列表。 */
  function refresh() {
    return viewMode.value === 'timeline' ? loadTimeline() : load()
  }

  const { guardAssignee, onComplete, openEvidenceView } = useNurseTaskComplete({
    myEmpNo,
    message: uiNotice,
    qcTask,
    careEvidenceModalShow,
    careEvidenceMode,
  })

  async function openSheetFill(row: NurseTaskItem) {
    if (!guardAssignee(row)) return
    sheetTask.value = row
    sheetPatient.value = null
    sheetDrawerShow.value = true
    try {
      const beds = await listBedPatients(wardCode.value, row.cureNo)
      sheetPatient.value = beds.find((b) => b.cureNo === row.cureNo) ?? beds[0] ?? null
    } catch {
      /* 抽屉仍可用任务行字段拼 $Param */
    }
  }

  function onSheetDone() {
    void load()
  }

  onMounted(async () => {
    await loadWards()
    await load()
    void loadWardPatients()
  })
  watch(wardCode, () => {
    cureNos.value = []
    timelineItems.value = []
    void load()
    void loadWardPatients()
    if (viewMode.value === 'timeline') void loadTimeline()
  })
  watch(typeFilter, () => {
    void load()
  })
  watch(myPatientsOnly, () => {
    cureNos.value = []
    void load()
    if (viewMode.value === 'timeline') void loadTimeline()
  })
  watch(viewMode, (mode) => {
    // 切回列表时补拉一次，避免时间轴期间实时变更让列表过期
    if (mode === 'timeline') {
      void loadWardPatients()
      void loadTimeline()
    } else {
      void load()
    }
  })
  watch(cureNos, () => {
    if (viewMode.value === 'timeline') void loadTimeline()
  })
  useRealtimeReload(refresh, {
    types: ['TASK_CHANGED', 'PATIENT_CHANGED'],
    wardKeys: wardMatchKeys,
  })

  return {
    wardCode,
    uiNotice,
    loading,
    error,
    completingId,
    viewMode,
    timelineStartTime,
    timelineItems,
    timelineLoading,
    patientOptions,
    filter,
    typeFilter,
    cureNos,
    myPatientsOnly,
    sheetDrawerShow,
    sheetTask,
    sheetPatient,
    careEvidenceModalShow,
    careEvidenceMode,
    qcTask,
    pendingCount,
    visible,
    shownRows,
    hasMore,
    load,
    refresh,
    loadMore,
    onComplete,
    openEvidenceView,
    openSheetFill,
    onSheetDone,
  }
}
