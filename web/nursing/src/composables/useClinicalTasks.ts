import { computed, inject, onMounted, onUnmounted, ref, watch, type Ref } from 'vue'
import { useRoute } from 'vue-router'
import { listNurseTasks, type NurseTaskItem } from '../api/nurseTasks'
import { useNurseTaskComplete } from './useNurseTaskComplete'
import { useRealtimeReload } from './useRealtimeReload'
import { injectSession } from './useSession'
import {
  matchNurseTaskStatusFilter,
  type NurseTaskStatusFilter,
} from '../utils/nurseTaskStatus'
import { type NurseTaskTypeFilter } from '../utils/nurseTaskType'
import type { BedPatient } from '../types/bed'
import { createUiNotice } from '../utils/uiNotice'

/** 床旁护理任务：按 cureNo；质控与床旁执行已抽离。 */
export function useClinicalTasks() {
  const route = useRoute()
  const uiNotice = createUiNotice()
  const { session } = injectSession()
  const clinicalPatient = inject<Ref<BedPatient | null>>('clinicalPatient', ref(null))
  const myEmpNo = computed(() => session.value?.user.empNo?.trim() || '')

  const cureNo = computed(() => String(route.query.cureNo ?? '').trim())
  const loading = ref(false)
  const error = ref('')
  const completingId = ref<string | null>(null)
  const tasks = ref<NurseTaskItem[]>([])
  const filter = ref<NurseTaskStatusFilter>('pending')
  const typeFilter = ref<NurseTaskTypeFilter>('all')
  const sheetDrawerShow = ref(false)
  const sheetTask = ref<NurseTaskItem | null>(null)
  const careEvidenceModalShow = ref(false)
  const careEvidenceMode = ref<'edit' | 'view'>('edit')
  const qcTask = ref<NurseTaskItem | null>(null)

  /** 无需执行任务在 plan_time 到点后自动移出待办：每分钟刷新一次判断基准 */
  const nowMs = ref(Date.now())
  const nowTimer = setInterval(() => {
    nowMs.value = Date.now()
  }, 60_000)
  onUnmounted(() => clearInterval(nowTimer))

  const pendingCount = computed(() =>
    tasks.value.filter((t) => matchNurseTaskStatusFilter(t, 'pending', nowMs.value)).length,
  )

  const visible = computed(() => {
    let list = tasks.value.filter((t) => matchNurseTaskStatusFilter(t, filter.value, nowMs.value))
    if (typeFilter.value !== 'all') {
      list = list.filter((t) => (t.taskType ?? '') === typeFilter.value)
    }
    return list
  })

  let loadSeq = 0

  async function load() {
    const seq = ++loadSeq
    error.value = ''
    if (!cureNo.value) {
      if (seq === loadSeq) tasks.value = []
      return
    }
    loading.value = true
    try {
      const rows = await listNurseTasks({
        cureNo: cureNo.value,
        taskType: typeFilter.value === 'all' ? undefined : typeFilter.value,
      })
      if (seq !== loadSeq) return
      tasks.value = rows
    } catch (e) {
      if (seq !== loadSeq) return
      tasks.value = []
      error.value = e instanceof Error ? e.message : '加载任务失败'
    } finally {
      if (seq === loadSeq) loading.value = false
    }
  }

  const { guardAssignee, onComplete, openEvidenceView } = useNurseTaskComplete({
    myEmpNo,
    message: uiNotice,
    qcTask,
    careEvidenceModalShow,
    careEvidenceMode,
  })

  function openSheetFill(row: NurseTaskItem) {
    if (!guardAssignee(row)) return
    sheetTask.value = row
    sheetDrawerShow.value = true
  }

  function onSheetDone() {
    void load()
  }

  onMounted(() => void load())
  watch(cureNo, () => void load())
  watch(typeFilter, () => void load())
  useRealtimeReload(load, {
    types: ['TASK_CHANGED', 'PATIENT_CHANGED'],
    cureNo,
  })

  return {
    clinicalPatient,
    uiNotice,
    cureNo,
    loading,
    error,
    completingId,
    filter,
    typeFilter,
    sheetDrawerShow,
    sheetTask,
    careEvidenceModalShow,
    careEvidenceMode,
    qcTask,
    pendingCount,
    visible,
    load,
    onComplete,
    openEvidenceView,
    openSheetFill,
    onSheetDone,
  }
}
