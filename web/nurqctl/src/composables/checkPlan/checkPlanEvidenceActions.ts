/**
 * 检查计划交证弹窗编排：打开表单 / 多份选择 / 交证落库本地拼。
 * 从 useCheckPlanDetail 拆出，降低主 composable 行数。
 */
import type { Ref } from 'vue'
import type { UiNoticeSink } from '../../utils/uiNotice'
import {
  saveCheckScoreEvidence,
  type QcCheckEvidenceForm,
  type QcCheckPlan,
  type QcCheckScore,
} from '../../api/check'
import { ApiError } from '../../api/http'
import type { ScoreDraft } from './checkPlanDetailTypes'

export type CheckPlanEvidenceActionsDeps = {
  scores: Ref<ScoreDraft[]>
  plan: Ref<QcCheckPlan | null>
  planId: () => number
  saving: Ref<boolean>
  message: Pick<UiNoticeSink, 'success' | 'error' | 'warning' | 'info'>
  evidenceModalShow: Ref<boolean>
  evidenceModalReadonly: Ref<boolean>
  evidenceTarget: Ref<{ itemId: number; form: QcCheckEvidenceForm } | null>
  evidencePickShow: Ref<boolean>
  evidencePickItemId: Ref<number | null>
  evidencePickReadonly: Ref<boolean>
  isSelfItem: (itemId: number) => boolean
  scoreEvidenceForms: (itemId: number) => QcCheckEvidenceForm[]
  evidenceReady: (itemId: number, draft: ScoreDraft) => boolean
  scoreMeta: (itemId: number) => QcCheckScore | undefined
}

export function createCheckPlanEvidenceActions(deps: CheckPlanEvidenceActionsDeps) {
  const {
    scores,
    plan,
    planId,
    saving,
    message,
    evidenceModalShow,
    evidenceModalReadonly,
    evidenceTarget,
    evidencePickShow,
    evidencePickItemId,
    evidencePickReadonly,
    isSelfItem,
    scoreEvidenceForms,
    evidenceReady,
    scoreMeta,
  } = deps

  /** 打开某一份证据表单 */
  function openScoreEvidenceForm(
    itemId: number,
    form: QcCheckEvidenceForm,
    readonly: boolean,
  ) {
    const draftRow = scores.value.find((s) => s.itemId === itemId)
    const draftData = draftRow?.evidenceDataByKey[form.key]
    const merged: QcCheckEvidenceForm =
      draftData != null ? { ...form, data: JSON.stringify(draftData) } : form
    evidenceTarget.value = { itemId, form: merged }
    evidenceModalReadonly.value = readonly
    evidenceModalShow.value = true
  }

  function openIssueEvidenceForm(form: QcCheckEvidenceForm) {
    evidenceTarget.value = { itemId: -1, form }
    evidenceModalReadonly.value = true
    evidenceModalShow.value = true
  }

  /**
   * 检查项：交证 / 已交后查看；自查项：只读查看。
   * 多份证据时弹出选择，由用户点选交哪一份。
   */
  function openScoreEvidence(itemId: number, opts?: { readonly?: boolean }) {
    const self = isSelfItem(itemId)
    const draftRow = scores.value.find((s) => s.itemId === itemId)
    const forms = scoreEvidenceForms(itemId)
    if (!forms.length) {
      message.info('本条目无需证据')
      return
    }
    if (self && (!draftRow || !evidenceReady(itemId, draftRow))) {
      message.info('病区尚未交证')
      return
    }
    const ready = !!draftRow && evidenceReady(itemId, draftRow)
    const readonly = opts?.readonly ?? (self || ready)

    if (forms.length === 1) {
      openScoreEvidenceForm(itemId, forms[0]!, readonly)
      return
    }
    evidencePickItemId.value = itemId
    evidencePickReadonly.value = readonly
    evidencePickShow.value = true
  }

  function onPickEvidenceFormClick(form: QcCheckEvidenceForm) {
    const itemId = evidencePickItemId.value
    if (itemId == null) return
    // 保留选择弹窗：多份证据可连续切换查看/交证，不必每次重开
    openScoreEvidenceForm(itemId, form, evidencePickReadonly.value)
  }

  async function onScoreEvidenceDone(key: string, data: Record<string, unknown>) {
    const itemId = evidenceTarget.value?.itemId
    if (itemId == null || itemId < 0) return
    const scoreId = scoreMeta(itemId)?.id
    if (scoreId == null) {
      message.error('条目得分不存在，请刷新后重试')
      return
    }
    // 交证走专用接口立即落库（避免整单 PUT 因其它字段校验失败）
    saving.value = true
    try {
      await saveCheckScoreEvidence(planId(), scoreId, {
        evidenceKey: key,
        evidenceData: data,
      })
      // 已落库才写本地草稿：失败时不保留 evidenceDataByKey，避免「假已交」骗过前端校验
      scores.value = scores.value.map((s) =>
        s.itemId === itemId
          ? { ...s, evidenceDataByKey: { ...s.evidenceDataByKey, [key]: data } }
          : s,
      )
      // 标记服务端 form.done；勿整单重拉冲掉未保存评定
      const rec = plan.value?.record
      if (rec?.scores) {
        plan.value = {
          ...plan.value!,
          record: {
            ...rec,
            scores: rec.scores.map((s) =>
              s.id !== scoreId
                ? s
                : {
                    ...s,
                    evidenceForms: (s.evidenceForms || []).map((f) =>
                      f.key === key ? { ...f, done: true, data: JSON.stringify(data) } : f,
                    ),
                  },
            ),
          },
        }
      }
      const draft = scores.value.find((s) => s.itemId === itemId)
      if (draft && evidenceReady(itemId, draft)) {
        message.success('证据已交齐并保存')
      } else {
        message.success('本份证据已保存，请继续选择其它证据交齐')
      }
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : '证据保存失败')
    } finally {
      saving.value = false
    }
  }

  return {
    openScoreEvidenceForm,
    openIssueEvidenceForm,
    openScoreEvidence,
    onPickEvidenceFormClick,
    onScoreEvidenceDone,
  }
}
