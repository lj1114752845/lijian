import type { ComputedRef, Ref } from 'vue'
import type { NurseTaskItem } from '../api/nurseTasks'
import type { UiNoticeSink } from '../utils/uiNotice'
import { hasCareEvidenceFilled, isCareEvidenceTask } from '../utils/careEvidenceTask'
import { nurseTaskAssigneeBlockReason } from '../utils/nurseTaskAssignee'

type Mode = 'edit' | 'view'

/**
 * 护理任务完成：交证弹窗；其余执行请至 PDA。
 * 危急值签收走全局弹窗 /critical-values/{id}/sign，不经本路径。
 * 质控/用药/输液/皮试/用血已抽离，不在本路径。
 */
export function useNurseTaskComplete(opts: {
  myEmpNo: Ref<string> | ComputedRef<string>
  message: Pick<UiNoticeSink, 'warning' | 'info'>
  qcTask: Ref<NurseTaskItem | null>
  careEvidenceModalShow: Ref<boolean>
  careEvidenceMode: Ref<Mode>
}) {
  function guardAssignee(row: NurseTaskItem): boolean {
    const reason = nurseTaskAssigneeBlockReason(row, opts.myEmpNo.value)
    if (!reason) return true
    opts.message.warning(reason)
    return false
  }

  async function onComplete(row: NurseTaskItem) {
    if (!guardAssignee(row)) return
    if (isCareEvidenceTask(row)) {
      opts.qcTask.value = row
      opts.careEvidenceMode.value = 'edit'
      opts.careEvidenceModalShow.value = true
      return
    }
    opts.message.info('执行请至 PDA')
  }

  function openEvidenceView(row: NurseTaskItem) {
    if (isCareEvidenceTask(row) && hasCareEvidenceFilled(row)) {
      opts.qcTask.value = row
      opts.careEvidenceMode.value = 'view'
      opts.careEvidenceModalShow.value = true
      return
    }
    opts.message.info('暂无已提交的证据')
  }

  return { guardAssignee, onComplete, openEvidenceView }
}
