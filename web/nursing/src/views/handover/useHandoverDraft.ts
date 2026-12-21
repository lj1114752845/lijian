/**
 * 交班草稿的脏检查与必填校验（业务：这一班改了什么、能不能提交）。
 * 基线取「打开班次时」的综述与每个病人行快照；提交前按模板必填字段逐人校验。
 */
import { ref, type Ref } from 'vue'
import { useMessage } from 'naive-ui'
import type { HandPatient, HandShiftDetail } from '../../types/handover'
import { fieldValue, modelFieldsOf } from './patientModel'

export type PatientEditDraft = {
  included: boolean
  focusNote: string
  situation: string
  background: string
  assessment: string
  recommendation: string
  todoText: string
}

export interface HandoverDraftDeps {
  detail: Ref<HandShiftDetail | null>
  selectedPatientId: Ref<number | null>
}

export function useHandoverDraft(deps: HandoverDraftDeps) {
  const message = useMessage()

  /** 打开班次时的综述/病人行基线；用于判断哪些内容需要保存、SSE 判定 dirty */
  const summaryBaseline = ref('')
  const patientBaseline = ref<Record<number, string>>({})

  function patientEditDraft(p: HandPatient): PatientEditDraft {
    return {
      included: p.included,
      focusNote: p.focusNote ?? '',
      situation: p.situation ?? '',
      background: p.background ?? '',
      assessment: p.assessment ?? '',
      recommendation: p.recommendation ?? '',
      todoText: p.todoText ?? '',
    }
  }

  function patientDraftKey(p: HandPatient): string {
    return JSON.stringify({ id: p.id, ...patientEditDraft(p) })
  }

  function markEditClean() {
    const d = deps.detail.value
    summaryBaseline.value = d?.shift.summary ?? ''
    const map: Record<number, string> = {}
    for (const p of d?.patients ?? []) map[p.id] = patientDraftKey(p)
    patientBaseline.value = map
  }

  function isEditDirty(): boolean {
    const d = deps.detail.value
    if (!d) return false
    if ((d.shift.summary ?? '') !== summaryBaseline.value) return true
    return d.patients.some((p) => patientBaseline.value[p.id] !== patientDraftKey(p))
  }

  /** 清空基线（切换班次/重载时） */
  function resetBaselines() {
    summaryBaseline.value = ''
    patientBaseline.value = {}
  }

  function validateRequiredFields(): boolean {
    for (const p of deps.detail.value?.patients ?? []) {
      if (!p.included) continue
      for (const field of modelFieldsOf(p)) {
        if (!field.required) continue
        if (!fieldValue(p, field.code).trim()) {
          deps.selectedPatientId.value = p.id
          message.warning(`床${p.bedNo || '—'} ${p.patientName} 的「${field.label}」为必填`)
          return false
        }
      }
    }
    return true
  }

  return {
    summaryBaseline,
    patientBaseline,
    patientEditDraft,
    patientDraftKey,
    markEditClean,
    isEditDirty,
    resetBaselines,
    validateRequiredFields,
  }
}
