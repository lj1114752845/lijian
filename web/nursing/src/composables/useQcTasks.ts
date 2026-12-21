import { computed, onMounted, onUnmounted, ref } from 'vue'
import {
  listMyCheckIssues,
  listMyCheckScores,
  type CheckIssueTodo,
  type CheckItemTodo,
} from '../api/checkIssues'
import { listMyAdverseActions, type AdverseActionTodo } from '../api/adverseActions'
import { createDebouncedReload } from './useRealtimeReload'
import { onRealtimeEvent, type RealtimeEvent } from '../api/realtime'
import { hasPermission } from '../data/menus'
import { injectSession } from './useSession'
import {
  checkItemLineAsTaskRow,
  checkLineAsTaskRow,
  checkLineNeedsEvidence,
  checkLineRunnable,
  type CheckItemPendingLine,
  type CheckPendingLine,
} from '../utils/qcCheckLines'
import {
  adverseLineAsTaskRow,
  adverseLineNeedsEvidence,
  adverseLineRunnable,
  type AdversePendingLine,
} from '../utils/qcAdverseLines'
import { completeQcAdverseTask } from '../utils/qcAdverseTask'
import { completeQcCheckTask } from '../utils/qcCheckTask'
import {
  buildQcTaskBlocks,
  countQcTaskPending,
  type QcTaskKindFilter,
} from '../utils/qcTaskBlocks'
import type { NurseTaskItem } from '../api/nurseTasks'

const PAGE_SIZE = 40

type QcTaskFeedback = {
  type: 'error' | 'info' | 'success'
  message: string
}

/**
 * 护理端质控待办：加载/完成/弹窗状态与 SSE 刷新。
 */
export function useQcTasks() {
  const { session } = injectSession()
  const loading = ref(false)
  const feedback = ref<QcTaskFeedback | null>(null)
  const completingKey = ref<string | null>(null)
  const kindFilter = ref<QcTaskKindFilter>('all')
  const checkRows = ref<CheckIssueTodo[]>([])
  const checkSelfRows = ref<CheckItemTodo[]>([])
  const adverseRows = ref<AdverseActionTodo[]>([])
  const shownLimit = ref(PAGE_SIZE)

  const checkModalShow = ref(false)
  const checkModalMode = ref<'edit' | 'view'>('edit')
  const checkTask = ref<NurseTaskItem | null>(null)
  const adverseModalShow = ref(false)
  const adverseModalReadonly = ref(false)
  const adverseTask = ref<NurseTaskItem | null>(null)

  const canCheck = computed(() =>
    hasPermission(session.value?.user?.permissions, 'clinical:qc-check', session.value?.user?.reserved),
  )
  const canAdverse = computed(() =>
    hasPermission(session.value?.user?.permissions, 'clinical:qc-adverse', session.value?.user?.reserved),
  )

  const kindTabs = computed(() => {
    const tabs: { key: QcTaskKindFilter; label: string }[] = [{ key: 'all', label: '全部' }]
    if (canCheck.value) tabs.push({ key: 'check', label: '检查' })
    if (canAdverse.value) tabs.push({ key: 'adverse', label: '不良措施' })
    return tabs
  })

  const blocks = computed(() =>
    buildQcTaskBlocks({
      kindFilter: kindFilter.value,
      canCheck: canCheck.value,
      canAdverse: canAdverse.value,
      checkRows: checkRows.value,
      checkSelfRows: checkSelfRows.value,
      adverseRows: adverseRows.value,
    }),
  )

  const pendingCount = computed(() => countQcTaskPending(blocks.value))
  const shownBlocks = computed(() => blocks.value.slice(0, shownLimit.value))
  const hasMore = computed(() => shownBlocks.value.length < blocks.value.length)

  function setFeedback(type: QcTaskFeedback['type'], message: string) {
    feedback.value = { type, message }
  }

  function setKind(key: QcTaskKindFilter) {
    kindFilter.value = key
    shownLimit.value = PAGE_SIZE
  }

  function loadMore() {
    shownLimit.value += PAGE_SIZE
  }

  async function load() {
    loading.value = true
    try {
      const jobs: Promise<void>[] = []
      if (canCheck.value) {
        jobs.push(
          listMyCheckIssues().then((list) => {
            checkRows.value = list
          }),
        )
        jobs.push(
          listMyCheckScores().then((list) => {
            checkSelfRows.value = list || []
          }),
        )
      } else {
        checkRows.value = []
        checkSelfRows.value = []
      }
      if (canAdverse.value) {
        jobs.push(
          listMyAdverseActions().then((list) => {
            adverseRows.value = list || []
          }),
        )
      } else {
        adverseRows.value = []
      }
      await Promise.all(jobs)
      shownLimit.value = PAGE_SIZE
      if (kindFilter.value === 'check' && !canCheck.value) kindFilter.value = 'all'
      if (kindFilter.value === 'adverse' && !canAdverse.value) kindFilter.value = 'all'
    } catch (e) {
      setFeedback('error', e instanceof Error ? e.message : '加载失败')
    } finally {
      loading.value = false
    }
  }

  onMounted(() => void load())

  const rtReload = createDebouncedReload(() => load())
  const stopRt = onRealtimeEvent((e: RealtimeEvent) => {
    if (
      e.type === 'CHECK_CHANGED' ||
      e.type === 'ADVERSE_CHANGED' ||
      e.type === 'TASK_CHANGED'
    ) {
      rtReload.schedule()
    }
  })
  onUnmounted(() => {
    rtReload.dispose()
    stopRt()
  })

  function viewCheckEvidence(line: CheckPendingLine | CheckItemPendingLine) {
    if (line.kind !== 'EVIDENCE' || !line.evidence) {
      setFeedback('info', '无可查看的证据')
      return
    }
    if (!(line.evidence.data || '').toString().trim()) {
      setFeedback('info', '该证据尚未填写')
      return
    }
    const isItem = 'itemContent' in line.todo
    checkTask.value = isItem
      ? checkItemLineAsTaskRow(line as CheckItemPendingLine)
      : checkLineAsTaskRow(line as CheckPendingLine)
    checkModalMode.value = 'view'
    checkModalShow.value = true
  }

  async function runCheck(line: CheckPendingLine) {
    if (!checkLineRunnable(line)) return
    const task = checkLineAsTaskRow(line)
    if (checkLineNeedsEvidence(line)) {
      checkTask.value = task
      checkModalMode.value = 'edit'
      checkModalShow.value = true
      return
    }
    completingKey.value = line.key
    try {
      await completeQcCheckTask(task)
      setFeedback('success', '已完成')
      await load()
    } catch (e) {
      setFeedback('error', e instanceof Error ? e.message : '执行失败')
    } finally {
      completingKey.value = null
    }
  }

  async function runCheckSelf(line: CheckItemPendingLine) {
    if (!checkLineRunnable(line)) return
    const task = checkItemLineAsTaskRow(line)
    if (checkLineNeedsEvidence(line)) {
      checkTask.value = task
      checkModalMode.value = 'edit'
      checkModalShow.value = true
      return
    }
    completingKey.value = line.key
    try {
      await completeQcCheckTask(task)
      setFeedback('success', '已完成')
      await load()
    } catch (e) {
      setFeedback('error', e instanceof Error ? e.message : '执行失败')
    } finally {
      completingKey.value = null
    }
  }

  function viewAdverseEvidence(line: AdversePendingLine) {
    if (line.kind !== 'EVIDENCE' || !line.evidence) {
      setFeedback('info', '无可查看的证据')
      return
    }
    if (!(line.evidence.data || '').toString().trim()) {
      setFeedback('info', '该证据尚未填写')
      return
    }
    adverseTask.value = adverseLineAsTaskRow(line)
    adverseModalReadonly.value = true
    adverseModalShow.value = true
  }

  async function runAdverse(line: AdversePendingLine) {
    if (!adverseLineRunnable(line)) return
    const task = adverseLineAsTaskRow(line)
    if (adverseLineNeedsEvidence(line)) {
      adverseTask.value = task
      adverseModalReadonly.value = false
      adverseModalShow.value = true
      return
    }
    completingKey.value = line.key
    try {
      await completeQcAdverseTask(task)
      setFeedback('success', '已完成')
      await load()
    } catch (e) {
      setFeedback('error', e instanceof Error ? e.message : '执行失败')
    } finally {
      completingKey.value = null
    }
  }

  return {
    loading,
    feedback,
    completingKey,
    kindFilter,
    kindTabs,
    blocks,
    pendingCount,
    shownBlocks,
    hasMore,
    checkModalShow,
    checkModalMode,
    checkTask,
    adverseModalShow,
    adverseModalReadonly,
    adverseTask,
    setKind,
    loadMore,
    load,
    viewCheckEvidence,
    runCheck,
    runCheckSelf,
    viewAdverseEvidence,
    runAdverse,
  }
}
