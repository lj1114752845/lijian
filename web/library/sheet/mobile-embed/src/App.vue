<script setup lang="ts">
/**
 * Flutter WebView 文书页。
 * 协议：页面加载后 postMessage {type:'ready'} → 宿主 runJavaScript sheetEmbed.bootstrap(payload)
 * 暴露 window.sheetEmbed.{bootstrap,saveDraft,submit,setAccessToken}
 */
import { computed, nextTick, reactive, ref, shallowRef } from 'vue'
import { showToast } from 'vant'
import { configHasWeightedScores, type RecordData, type SheetConfigData, type SheetInteractionMode } from '@sheet/core'

import MobileSheetForm from './form/MobileSheetForm.vue'
import type { MobileSheetFormHost } from './form/mobileSheetHost'
import { request, setAccessToken } from './api/http'
import {
  assessmentToRecord,
  getSheetLookupConfig,
  openSheetAssessment,
  recordToDetails,
  recordToSubSheets,
  saveSheetAssessmentDraft,
  submitSheetAssessment,
  type SheetAssessmentData,
} from './api/sheet'
import { createApiExecutor, createConfirm, createServerSql } from './hostAdapters'
import { createTableSheetDataSource } from './form/tableSheet/createTableSheetDataSource'

declare global {
  interface Window {
    sheetEmbed?: {
      bootstrap: (payload: BootstrapPayload) => Promise<void>
      saveDraft: () => Promise<void>
      submit: () => Promise<void>
      setAccessToken: (token: string) => void
      getVoiceInput: () => {
        fields: Array<Record<string, unknown>>
        currentValues: Record<string, string>
      } | null
      applyVoiceValues: (rows: Array<{ code: string; value: string }>) => Promise<void>
    }
    SheetBridge?: { postMessage: (msg: string) => void }
  }
}

export interface BootstrapPayload {
  accessToken: string
  sheetCode: string
  recordId?: string | null
  mode?: string
  patientId?: string | null
  visitId?: string | null
  operator?: { code?: string; name?: string }
  externalParams?: Record<string, unknown>
  nurseTaskId?: string | null
  bloodBagId?: string | null
  bloodAction?: string | null
  bloodProofs?: { expect: string; value: string }[] | null
  /** 不良事件证据：直接用快照，不拉文书模板、不进文书台账 */
  sheetConfig?: SheetConfigData | null
  submitKind?: string | null
  actionId?: number | null
  /** 质控端交证时带上计划 id，走 /check-plans/...；护理端自查/整改任务不传 */
  planId?: number | null
  evidenceKey?: string | null
  wardCode?: string | null
  /**
   * 宿主导航栏标题。证据模板常共用「整改完成证据」配置名，须由入口覆盖展示名
   *（检查交证 / 整改交证 / 任务标题等）。
   */
  pageTitle?: string | null
  /** 打回后再改：预填上次证据 RecordData */
  initialRecord?: RecordData | null
  /** 护理挂证：宿主扫码页产出的 proofs，随 complete 提交 */
  proofs?: { expect: string; value: string }[] | null
}

type FormExpose = {
  exportJSON: (o?: { changedOnly?: boolean }) => Promise<RecordData>
  validateAll: () => Promise<{ valid: boolean; errors: Record<string, string[]> }>
  getVoiceInput: () => {
    fields: Array<Record<string, unknown>>
    currentValues: Record<string, string>
  }
  applyVoiceValues: (rows: Array<{ code: string; value: string }>) => Promise<void>
}

const booted = ref(false)
const errorText = ref('')
const formConfig = shallowRef<SheetConfigData | null>(null)
const formRecord = shallowRef<RecordData | null>(null)
const formRef = ref<FormExpose | null>(null)
const activeRecordId = ref<string | null>(null)
const nurseTaskId = ref<string | null>(null)
const bloodBagId = ref<string | null>(null)
const bloodAction = ref<string | null>(null)
const bloodProofs = ref<{ expect: string; value: string }[]>([])
const submitKind = ref('')
const actionId = ref<number | null>(null)
const planId = ref<number | null>(null)
const evidenceKey = ref<string | null>(null)
const wardCode = ref('')
const patientId = ref('')
const visitId = ref<string | null>(null)
const cureNo = ref('')
const operator = ref<{ code?: string; name?: string }>({})
const externalParams = ref<Record<string, unknown>>({})
const interactionMode = ref<SheetInteractionMode>('edit')
const sheetName = ref('')
const proofs = ref<{ expect: string; value: string }[]>([])

function postToFlutter(event: Record<string, unknown>): void {
  try {
    window.SheetBridge?.postMessage(JSON.stringify(event))
  } catch {
    // ignore
  }
}

function onHostError(message: string): void {
  postToFlutter({ type: 'error', message })
}

function uploadCategory(controlType: string): string {
  if (controlType === 'Image') return 'QC_ADVERSE_PHOTO'
  if (controlType === 'Video') return 'QC_ADVERSE_VIDEO'
  return 'QC_ADVERSE_FILE'
}

const host = computed((): MobileSheetFormHost => ({
  confirm: createConfirm(),
  api: createApiExecutor(onHostError),
  serverSql: createServerSql(onHostError),
  tableSheet: createTableSheetDataSource(onHostError),
  async uploadFile(args) {
    const form = new FormData()
    const localName = args.file.name.trim() || 'file'
    form.append('file', args.file, localName)
    const q = new URLSearchParams({ category: uploadCategory(args.controlType), fileName: localName })
    if (wardCode.value.trim()) q.set('wardCode', wardCode.value.trim())
    const vo = await request<{ url: string; fileName?: string }>(
      `/upload-resources?${q.toString()}`,
      { method: 'POST', body: form },
    )
    // 资源表 fileName 为原名；写入 text，勿用 URL 落盘名
    const name = (vo.fileName || localName || '附件').trim() || '附件'
    return { url: vo.url, name }
  },
  async resolveUploadName(url) {
    try {
      const vo = await request<{ fileName?: string }>(
        `/upload-resources/by-url?${new URLSearchParams({ url }).toString()}`,
      )
      const name = (vo.fileName || '').trim()
      return name || null
    } catch {
      return null
    }
  },
  async deleteUpload(ref) {
    const url = String(ref.url || '').trim()
    if (!url) return
    const q = new URLSearchParams({ url })
    await request<unknown>(`/upload-resources/by-url?${q.toString()}`, { method: 'DELETE' })
  },
}))

const session = reactive({ busy: false })

/** Form API 契约：必须走 exportJSON（含投影 / subSheets），禁止 engine.* 回退 */
async function exportPayload(): Promise<RecordData | null> {
  const api = formRef.value
  if (!api?.exportJSON) return null
  return await api.exportJSON()
}

/** 引擎 RecordData，或预览接口的 SheetAssessmentVo */
function coerceInitialRecord(seed: unknown): RecordData | null {
  if (!seed || typeof seed !== 'object') return null
  const s = seed as Record<string, unknown>
  if (s.record && typeof s.record === 'object' && 'details' in s) {
    return seed as RecordData
  }
  if (typeof s.sheetCode === 'string' && s.details && typeof s.details === 'object') {
    return assessmentToRecord(seed as SheetAssessmentData)
  }
  return null
}

async function bootstrap(payload: BootstrapPayload): Promise<void> {
  try {
    errorText.value = ''
    setAccessToken(payload.accessToken || '')
    const code = (payload.sheetCode || '').trim()
    if (!code) throw new Error('缺少 sheetCode')

    patientId.value = (payload.patientId || '').trim()
    visitId.value = payload.visitId?.toString() ?? null
    operator.value = payload.operator ?? {}
    externalParams.value = { ...(payload.externalParams ?? {}) }
    cureNo.value = String(externalParams.value.CureNo ?? '').trim()
    nurseTaskId.value = payload.nurseTaskId?.toString() ?? null
    bloodBagId.value = payload.bloodBagId?.toString() ?? null
    bloodAction.value = payload.bloodAction?.toString() ?? null
    bloodProofs.value = payload.bloodProofs ?? []
    submitKind.value = (payload.submitKind || '').trim()
    actionId.value = payload.actionId != null && payload.actionId > 0 ? payload.actionId : null
    planId.value = payload.planId != null && payload.planId > 0 ? payload.planId : null
    evidenceKey.value = payload.evidenceKey?.toString().trim() || null
    wardCode.value = (payload.wardCode || '').trim()
    proofs.value = Array.isArray(payload.proofs)
      ? payload.proofs
          .map((p) => ({
            expect: String(p?.expect ?? '').trim(),
            value: String(p?.value ?? '').trim(),
          }))
          .filter((p) => p.expect && p.value)
      : []

    const mode = (payload.mode || 'edit').toLowerCase()
    interactionMode.value =
      mode === 'readonly' || mode === 'view' || mode === 'disabled' ? 'disabled' : 'edit'

    const inline = payload.sheetConfig
    const cfg = inline && typeof inline === 'object'
      ? inline
      : ((await getSheetLookupConfig(code)) as SheetConfigData)
    formConfig.value = cfg
        const hostTitle = (payload.pageTitle || '').trim()
    sheetName.value = hostTitle || cfg.name || code

    // 有 recordId 时拉台账明细（源文书预览）；证据快照无 id，走 initialRecord。
    // 兼容：预览接口常把 SheetAssessmentVo 直接塞进 initialRecord，需转成引擎 RecordData。
    const rid = (payload.recordId || '').trim()
    if (rid) {
      const opened = await openSheetAssessment(rid)
      activeRecordId.value = opened.id
      formRecord.value = assessmentToRecord(opened)
      if (!patientId.value) patientId.value = (opened.patientId || '').trim()
      if (!visitId.value) visitId.value = opened.visitId?.toString() ?? null
      if (!cureNo.value) cureNo.value = (opened.cureNo || '').trim()
      if (opened.status === 2) interactionMode.value = 'disabled'
      // 台账文书：未指定 pageTitle 时用评估名称
      if (!hostTitle && opened.sheetName) {
        sheetName.value = String(opened.sheetName).trim() || sheetName.value
      }
    } else {
      activeRecordId.value = null
      formRecord.value = coerceInitialRecord(payload.initialRecord)
    }

    booted.value = true
    await nextTick()
    postToFlutter({ type: 'loaded', name: sheetName.value })
    // 初始分可能在 ready 后由 scoreChange 再推
  } catch (e) {
    const message = e instanceof Error ? e.message : String(e)
    errorText.value = message
    postToFlutter({ type: 'error', message })
  }
}

async function saveDraft(): Promise<void> {
  if (session.busy) return
  if (interactionMode.value !== 'edit') {
    postToFlutter({ type: 'error', message: '已归档不可修改' })
    return
  }
  if (!formConfig.value) {
    postToFlutter({ type: 'error', message: '文书未就绪' })
    return
  }
  if (!patientId.value || !cureNo.value) {
    postToFlutter({ type: 'error', message: '缺少病人信息' })
    return
  }
  session.busy = true
  try {
    const data = await exportPayload()
    if (!data) {
      postToFlutter({ type: 'error', message: '文书未就绪' })
      return
    }
    const res = await saveSheetAssessmentDraft({
      id: activeRecordId.value,
      sheetCode: formConfig.value.code,
      patientId: patientId.value,
      cureNo: cureNo.value,
      visitId: visitId.value,
      score: data.record.score ?? null,
      details: recordToDetails(data),
      detailsMerge: Boolean(activeRecordId.value),
      subSheets: recordToSubSheets(data),
    })
    activeRecordId.value = res.id
    formRecord.value = {
      record: {
        ...data.record,
        id: res.id as unknown as number,
        sheetCode: formConfig.value.code,
        status: 1,
      },
      details: data.details,
    }
    postToFlutter({ type: 'saved', action: 'draft', id: res.id })
  } catch (e) {
    postToFlutter({ type: 'error', message: e instanceof Error ? e.message : '暂存失败' })
  } finally {
    session.busy = false
  }
}

async function submit(): Promise<void> {
  if (session.busy) return
  if (interactionMode.value !== 'edit') {
    postToFlutter({ type: 'error', message: '已归档不可修改' })
    return
  }
  if (!formConfig.value) {
    postToFlutter({ type: 'error', message: '文书未就绪' })
    return
  }
  const wardForm =
    submitKind.value === 'adverse-evidence' ||
    submitKind.value === 'care-evidence' ||
    submitKind.value === 'qc-risk-evidence' ||
    submitKind.value === 'check-evidence' ||
    submitKind.value === 'check-score-evidence'
  if (!wardForm && (!patientId.value || !cureNo.value)) {
    postToFlutter({ type: 'error', message: '缺少病人信息' })
    return
  }
  // 校验期即持锁，避免双击重复提交
  session.busy = true
  try {
    const api = formRef.value
    if (!api?.validateAll) {
      postToFlutter({ type: 'error', message: '文书未就绪' })
      return
    }
    const result = await api.validateAll()
    if (!result.valid) {
      const first = Object.values(result.errors)
        .flat()
        .find((m) => m.trim().length > 0)
      showToast(first || '请填写必填项')
      postToFlutter({ type: 'error', message: first || '请填写必填项' })
      return
    }
    const data = await exportPayload()
    if (!data) {
      postToFlutter({ type: 'error', message: '文书未就绪' })
      return
    }
    if (submitKind.value === 'adverse-evidence') {
      const id = actionId.value
      if (id == null) {
        postToFlutter({ type: 'error', message: '整改措施编号缺失' })
        return
      }
      await request<unknown>(`/qc/adverse-actions/${id}/complete`, {
        method: 'POST',
        body: JSON.stringify({
          evidenceKey: evidenceKey.value,
          evidenceData: data,
        }),
      })
      interactionMode.value = 'disabled'
      postToFlutter({ type: 'saved', action: 'submit', id: String(id) })
      return
    }
    if (submitKind.value === 'care-evidence') {
      const taskId = (nurseTaskId.value || '').trim()
      if (!taskId) {
        postToFlutter({ type: 'error', message: '护理任务编号缺失' })
        return
      }
      const vo = await request<{ id?: string; completed?: boolean }>(
        `/nurse-tasks/${encodeURIComponent(taskId)}/complete`,
        {
          method: 'POST',
          body: JSON.stringify({
            evidenceKey: evidenceKey.value,
            evidenceData: data,
            ...(proofs.value.length > 0 ? { proofs: proofs.value } : {}),
          }),
        },
      )
      // 多证据：关页刷新后再次进入交下一份（页内 evidenceKey 不会换）
      if (vo?.completed === false) {
        interactionMode.value = 'disabled'
        postToFlutter({
          type: 'saved',
          action: 'submit',
          id: taskId,
          partial: true,
          message: '证据已保存，请再次执行提交其余证据',
        })
        return
      }
      interactionMode.value = 'disabled'
      postToFlutter({ type: 'saved', action: 'submit', id: taskId })
      return
    }
    if (submitKind.value === 'qc-risk-evidence') {
      const id = actionId.value
      if (id == null) {
        postToFlutter({ type: 'error', message: '高危措施编号缺失' })
        return
      }
      const vo = await request<{ completed?: boolean }>(`/qc/risk-measures/${id}/complete`, {
        method: 'POST',
        body: JSON.stringify({
          evidenceKey: evidenceKey.value,
          evidenceData: data,
        }),
      })
      if (vo?.completed === false) {
        postToFlutter({ type: 'error', message: '证据已保存，请继续提交其余证据' })
        return
      }
      interactionMode.value = 'disabled'
      postToFlutter({ type: 'saved', action: 'submit', id: String(id) })
      return
    }
    if (submitKind.value === 'check-evidence' || submitKind.value === 'check-score-evidence') {
      const id = actionId.value
      if (id == null) {
        postToFlutter({
          type: 'error',
          message: submitKind.value === 'check-score-evidence' ? '条目编号缺失' : '检查问题编号缺失',
        })
        return
      }
      // 有 planId = 质控工作台交证；无 = 护理端自查/整改任务
      const pid = planId.value
      const path =
        submitKind.value === 'check-score-evidence'
          ? pid != null
            ? `/qc/check-plans/${pid}/scores/${id}/evidence`
            : `/qc/check-scores/${id}/complete`
          : pid != null
            ? `/qc/check-plans/${pid}/issues/${id}/complete`
            : `/qc/check-issues/${id}/complete`
      await request<unknown>(path, {
        method: 'POST',
        body: JSON.stringify({
          evidenceKey: evidenceKey.value,
          evidenceData: data,
        }),
      })
      interactionMode.value = 'disabled'
      postToFlutter({ type: 'saved', action: 'submit', id: String(id) })
      return
    }
    const res = await submitSheetAssessment({
      id: activeRecordId.value,
      sheetCode: formConfig.value.code,
      patientId: patientId.value,
      cureNo: cureNo.value,
      visitId: visitId.value,
      score: data.record.score ?? null,
      details: recordToDetails(data),
      detailsMerge: Boolean(activeRecordId.value),
      nurseTaskId: nurseTaskId.value,
      bloodBagId: bloodBagId.value,
      bloodAction: bloodAction.value,
      bloodProofs: bloodProofs.value,
      subSheets: recordToSubSheets(data),
    })
    activeRecordId.value = res.id
    interactionMode.value = 'disabled'
    postToFlutter({
      type: 'saved',
      action: 'submit',
      id: res.id,
      measurePrompt: res.measurePrompt ?? null,
    })
  } catch (e) {
    postToFlutter({ type: 'error', message: e instanceof Error ? e.message : '归档失败' })
  } finally {
    session.busy = false
  }
}

function onScoreChange(score: number | null): void {
  postToFlutter({
    type: 'score',
    score,
    // 与 PC 一致：看模板是否含加权选项，勿用「总分是否非 0」推断
    hasScores: configHasWeightedScores(formConfig.value),
  })
}

window.sheetEmbed = {
  bootstrap,
  saveDraft,
  submit,
  setAccessToken: (token: string) => setAccessToken(token),
  getVoiceInput: () => formRef.value?.getVoiceInput() ?? null,
  applyVoiceValues: async (rows) => {
    try {
      const form = formRef.value
      if (!form) throw new Error('文书未就绪')
      await form.applyVoiceValues(rows)
      postToFlutter({ type: 'voiceApplied', count: rows.length })
    } catch (e) {
      postToFlutter({
        type: 'voiceError',
        message: e instanceof Error ? e.message : String(e),
      })
    }
  },
}

// 通知 Flutter 可以 bootstrap
postToFlutter({ type: 'ready' })
</script>

<template>
  <div class="embed-root">
    <div v-if="errorText" class="embed-error">{{ errorText }}</div>
    <MobileSheetForm
      v-else-if="booted && formConfig"
      ref="formRef"
      :config="formConfig"
      :record="formRecord"
      :operator="operator"
      :patient-id="patientId"
      :visit-id="visitId"
      :external-params="externalParams"
      :host="host"
      :interaction-mode="interactionMode"
      @score-change="onScoreChange"
    />
    <div v-else class="embed-wait">正在打开文书…</div>
  </div>
</template>

<style scoped>
.embed-root {
  min-height: 100vh;
  background: #eef2f6;
}
.embed-error,
.embed-wait {
  padding: 32px 20px;
  text-align: center;
  color: #5b6b7c;
  font-size: 14px;
  line-height: 1.5;
}
.embed-error {
  color: #d03050;
}
</style>
