/**
 * 检查计划打分交证：就绪度 / 进度 / 文案（从 useCheckPlanDetail 按业务拆出）。
 * 依据 .rule/20、.rule/40：纯规则进本文件；弹窗编排仍在 composable。
 */
import type { QcCheckEvidenceForm, QcCheckScore } from '../../api/check'
import type { ScoreDraft } from './checkPlanDetailTypes'

export function scoreMetaOf(
  scores: QcCheckScore[] | null | undefined,
  itemId: number,
): QcCheckScore | undefined {
  return scores?.find((x) => x.itemId === itemId)
}

export function isSelfItem(score: QcCheckScore | undefined): boolean {
  return (score?.itemRole || '').toUpperCase() === 'SELF'
}

export function scoreEvidenceFormsOf(score: QcCheckScore | undefined): QcCheckEvidenceForm[] {
  return score?.evidenceForms || []
}

export function hasScoreEvidence(forms: QcCheckEvidenceForm[]): boolean {
  return forms.length > 0
}

export function evidenceReady(forms: QcCheckEvidenceForm[], draft: ScoreDraft): boolean {
  if (!forms.length) return true
  return forms.every((f) => f.done || !!draft.evidenceDataByKey[f.key])
}

export function evidenceProgress(
  forms: QcCheckEvidenceForm[],
  draft: ScoreDraft,
): { done: number; total: number } {
  const done = forms.filter((f) => f.done || !!draft.evidenceDataByKey[f.key]).length
  return { done, total: forms.length }
}

export function evidenceFillLabel(forms: QcCheckEvidenceForm[], draft: ScoreDraft): string {
  const { done, total } = evidenceProgress(forms, draft)
  if (done <= 0) return '交证'
  return `交证 ${done}/${total}`
}

export function evidencePickRowsOf(
  forms: QcCheckEvidenceForm[],
  draft: ScoreDraft | undefined,
): Array<{ form: QcCheckEvidenceForm; filled: boolean; title: string; hint: string }> {
  return forms.map((f) => {
    const filled = !!(f.done || (draft && draft.evidenceDataByKey[f.key]))
    const labels = (f.labels || []).join('、')
    const name = (f.name || '').trim() || '证据'
    return {
      form: f,
      filled,
      title: name,
      hint: labels || (filled ? '已交' : '未交'),
    }
  })
}
