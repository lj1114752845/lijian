/**
 * 检查计划「开始」：单病区 / 整组；提前于计划日需二次确认；可选通知执行人。
 */
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { useDialog, useMessage } from 'naive-ui'
import { startCheckBatch, startCheckPlan, type QcCheckPlan } from '../../api/check'
import { ApiError } from '../../api/http'
import { isEarlyStart } from '../../utils/checkPlanSchedule'
import type { PlanGroup } from './planGroups'

export type StartTarget = {
  mode: 'batch' | 'single'
  batchNo: string | null
  planId: number | null
  title: string
  wardLabels: string[]
  plannedCount: number
}

export function usePlanStart(opts: { loadPlans: () => Promise<void> }) {
  const router = useRouter()
  const message = useMessage()
  const dialog = useDialog()

  const startModal = ref(false)
  const starting = ref(false)
  const startTarget = ref<StartTarget | null>(null)

  function showStartModal(target: StartTarget) {
    startTarget.value = target
    startModal.value = true
  }

  function confirmEarlyThen(plannedDate: string, then: () => void) {
    if (!isEarlyStart(plannedDate)) {
      then()
      return
    }
    dialog.warning({
      title: '提前开始',
      content: `计划检查日为 ${plannedDate.slice(0, 10)}，今天尚未到日。确认提前开始？`,
      positiveText: '提前开始',
      negativeText: '取消',
      onPositiveClick: () => {
        then()
      },
    })
  }

  function openStartBatch(g: PlanGroup) {
    if (!g.batchNo) {
      const only = g.plans.find((p) => p.status === 'PLANNED')
      if (only) openStartSingle(only)
      return
    }
    if (g.plannedCount < 1) {
      message.warning('该检查组没有待执行病区')
      return
    }
    const planned = g.plans.filter((p) => p.status === 'PLANNED')
    const open = () =>
      showStartModal({
        mode: 'batch',
        batchNo: g.batchNo,
        planId: null,
        title: g.title,
        wardLabels: planned.map((p) => p.wardName || p.wardCode || '—'),
        plannedCount: planned.length,
      })
    confirmEarlyThen(g.plannedDate, open)
  }

  function openStartSingle(row: QcCheckPlan) {
    const open = () =>
      showStartModal({
        mode: 'single',
        batchNo: row.batchNo,
        planId: row.id,
        title: row.title,
        wardLabels: [row.wardName || row.wardCode || '—'],
        plannedCount: 1,
      })
    confirmEarlyThen(row.plannedDate, open)
  }

  async function confirmStart(notifyAssignee: boolean) {
    const t = startTarget.value
    if (!t) return
    starting.value = true
    try {
      if (t.mode === 'batch' && t.batchNo) {
        const result = await startCheckBatch({ batchNo: t.batchNo, notifyAssignee })
        message.success(
          notifyAssignee
            ? `已开始 ${result.startedPlanIds.length} 个病区并通知执行人`
            : `已开始 ${result.startedPlanIds.length} 个病区检查`,
        )
        startModal.value = false
        await opts.loadPlans()
      } else if (t.planId != null) {
        await startCheckPlan(t.planId, { notifyAssignee })
        message.success(notifyAssignee ? '已开始检查并通知执行人' : '已开始检查')
        startModal.value = false
        void router.push(`/check/plans/${t.planId}`)
      }
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '操作失败')
    } finally {
      starting.value = false
    }
  }

  return {
    startModal,
    starting,
    startTarget,
    openStartBatch,
    openStartSingle,
    confirmStart,
  }
}
