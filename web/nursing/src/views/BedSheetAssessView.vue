<script setup lang="ts">
import {
  computed,
  inject,
  onErrorCaptured,
  onMounted,
  onUnmounted,
  ref,
  watch,
  type Ref,
} from 'vue'
import { useRoute } from 'vue-router'
import { useDialog, useMessage } from 'naive-ui'
import type { CeSheetFormHost } from '@sheet/ce-gui'
import '@sheet/ce-gui/style.css'
import { CE_DEFAULT_PAGE_MARGINS, loadCePageMargins, withCePageMargins } from '../sheet/cePageOptions'
import { onRealtimeEvent } from '../api/realtime'
import {
  createNursingApiExecutor,
  createNursingServerSql,
  createNursingTableSheetDataSource,
} from '../sheet/hostAdapters'
import { installSheetTestHook } from '../sheet/sheetTestHook'
import { injectSession } from '../composables/useSession'
import { useWorkingWard } from '../composables/useWorkingWard'
import { useDirtyLeaveGuard } from '../composables/useDirtyLeaveGuard'
import { buildPatientExternalParams } from '../utils/sheetExternalParams'
import type { BedPatient } from '../types/bed'
import AssessCatalogPanel from './assess/AssessCatalogPanel.vue'
import type { AssessCatalogCtx, AssessEditorCtx, AssessPreviewCtx } from './assess/types'
import { useAssessCatalog } from './assess/useAssessCatalog'
import AssessEditorPane from './assess/AssessEditorPane.vue'
import AssessPrintPreview from './assess/AssessPrintPreview.vue'
import AssessMeasurePromptModal from './assess/AssessMeasurePromptModal.vue'
import { useAssessMeasurePrompt } from './assess/useAssessMeasurePrompt'
import { useAssessEditor } from './assess/useAssessEditor'
import { useAssessPersistence } from './assess/useAssessPersistence'
import { useAssessPrintPreview } from './assess/useAssessPrintPreview'

const route = useRoute()
const message = useMessage()
const dialog = useDialog()
const { session } = injectSession()
const { wardName } = useWorkingWard()

const clinicalPatient = inject<Ref<BedPatient | null>>('clinicalPatient', ref(null))

const cureNo = computed(() => String(route.query.cureNo ?? clinicalPatient.value?.cureNo ?? '').trim())
const patientId = computed(() => (clinicalPatient.value?.patientId ?? '').trim())
const visitId = computed(() => (clinicalPatient.value?.id ?? '').trim())

const operator = computed(() => ({
  code: session.value?.user.empNo || '',
  name: session.value?.user.name || '',
}))

const externalParams = computed(() =>
  buildPatientExternalParams(clinicalPatient.value, operator.value, wardName.value),
)

const confirmDialog = (msg: string) =>
  new Promise<boolean>((resolve) => {
    dialog.warning({
      title: '确认',
      content: msg,
      positiveText: '确定',
      negativeText: '取消',
      onPositiveClick: () => resolve(true),
      onNegativeClick: () => resolve(false),
      onClose: () => resolve(false),
    })
  })

const {
  treeLoading,
  expandedCats,
  catalogKeyword,
  filteredCatalogGroups,
  leftTab,
  historyLoading,
  historySelectedId,
  historyKeyword,
  filteredHistoryList,
  draftCount,
  loadTree,
  loadHistory,
  setLeftTab,
} = useAssessCatalog({ cureNo })

const {
  editorIdentity,
  editorPatientId,
  editorVisitId,
  editorExternalParams,
  interactionMode,
  editorLoading,
  saving,
  formConfig,
  formDocument,
  formRecord,
  formKey,
  formRef,
  formRenderError,
  formNotice,
  activeSheetCode,
  activeRecordId,
  liveScore,
  sheetHasScores,
  startNew,
  clearEditor,
  onScoreChange,
  hasUnsavedEditor,
  confirmDiscardEditor,
  confirmDeleteDraft,
  openHistoryRow,
} = useAssessEditor({
  patientId,
  visitId,
  cureNo,
  externalParams,
  leftTab,
  historySelectedId,
  loadHistory,
  confirmDialog,
})

const {
  measurePromptVisible,
  measurePrompt,
  selectedMeasureCodes,
  measureFreqByCode,
  measureGenerateCountByCode,
  applyingMeasures,
  closeMeasurePrompt,
  openMeasurePromptIfAny,
  confirmMeasurePrompt,
  skipMeasurePrompt,
} = useAssessMeasurePrompt({
  editorIdentity,
  activeSheetCode,
  formConfig,
})

const host: CeSheetFormHost = {
  confirm: confirmDialog,
  api: createNursingApiExecutor((err) => {
    message.warning(`文书接口：${err}`)
  }),
  serverSql: createNursingServerSql((err) => {
    message.warning(`文书SQL：${err}`)
  }),
  tableSheet: createNursingTableSheetDataSource((err) => {
    message.warning(`子文书：${err}`)
  }),
}

const showPrintPreview = ref(false)
const {
  captureFormRecord,
  clearFormNotice,
  ensureValidForSubmit,
  saveDraft,
  saveArchive,
} = useAssessPersistence({
  formRef,
  formConfig,
  formRecord,
  formKey,
  formNotice,
  activeSheetCode,
  activeRecordId,
  editorIdentity,
  interactionMode,
  saving,
  leftTab,
  historySelectedId,
  showPrintPreview,
  loadHistory,
  openMeasurePromptIfAny,
})

useDirtyLeaveGuard({ dirty: hasUnsavedEditor, confirm: confirmDialog })

const cePageMargins = ref<number[]>([...CE_DEFAULT_PAGE_MARGINS])
const ceEditorOptions = computed(() => withCePageMargins(null, cePageMargins.value))

const {
  printPreviewLoading,
  printPreviewReady,
  printPreviewMountable,
  printPreviewKey,
  printPreviewDocument,
  printPreviewRecord,
  openPrintPreview,
  onPrintPreviewReady,
  dispose: disposePrintPreview,
} = useAssessPrintPreview({
  editorIdentity,
  formConfig,
  formDocument,
  formRecord,
  activeRecordId,
  interactionMode,
  showPrintPreview,
  captureFormRecord,
})

onErrorCaptured((err) => {
  formRenderError.value = err instanceof Error ? err.message : String(err)
  return false
})

watch([patientId, visitId, cureNo], async (next, prev) => {
  if (next[0] === prev[0] && next[1] === prev[1] && next[2] === prev[2]) return
  if (!(await confirmDiscardEditor())) return
  if (measurePromptVisible.value) {
    closeMeasurePrompt()
    message.info('已切换病人，请重新归档后再勾选措施')
  }
  clearEditor()
  void loadHistory()
})

onMounted(() => {
  void loadTree()
  void loadHistory()
  void loadCePageMargins().then((m) => {
    cePageMargins.value = m
  })
})
const stopRealtime = onRealtimeEvent((e) => {
  if (e.type !== 'ASSESS_CHANGED') return
  if (!cureNo.value) return
  if (e.cureNo && e.cureNo !== cureNo.value) return
  void loadHistory()
})

const uninstallSheetTestHook = installSheetTestHook({
  isReady: () => Boolean(formRef.value?.ready && formRef.value?.engine),
  startNew,
  setFieldValue: async (code, value, text, additionalText) => {
    const eng = formRef.value?.engine
    if (!eng?.setFieldValue) throw new Error('文书引擎未就绪，无法 setFields')
    await eng.setFieldValue(code, value, text, additionalText)
  },
  getFieldValue: (code) => {
    const eng = formRef.value?.engine
    if (!eng?.getFieldValue) return null
    try {
      return eng.getFieldValue(code)
    } catch {
      return null
    }
  },
  validate: async () => {
    const ok = await ensureValidForSubmit()
    const result = await formRef.value?.validateAll?.().catch(() => null)
    return {
      valid: ok,
      errors: result?.errors ?? {},
      notice: formNotice.value,
    }
  },
  saveDraft,
  submit: saveArchive,
  snapshot: () => ({
    sheetCode: activeSheetCode.value,
    recordId: activeRecordId.value,
    mode: interactionMode.value,
    cureNo: editorIdentity.value?.cureNo ?? '',
    patientId: editorIdentity.value?.patientId ?? '',
    score: liveScore.value,
    ready: Boolean(formRef.value?.ready && formRef.value?.engine),
  }),
})

onUnmounted(() => {
  stopRealtime()
  uninstallSheetTestHook()
  disposePrintPreview()
})

const catalogCtx: AssessCatalogCtx = {
  cureNo,
  treeLoading,
  expandedCats,
  catalogKeyword,
  filteredCatalogGroups,
  leftTab,
  historyLoading,
  historySelectedId,
  historyKeyword,
  filteredHistoryList,
  draftCount,
  startNew,
  setLeftTab,
  confirmDeleteDraft,
  openHistoryRow,
}

const previewCtx: AssessPreviewCtx = {
  showPrintPreview,
  formConfig,
  printPreviewLoading,
  printPreviewReady,
  printPreviewMountable,
  printPreviewKey,
  printPreviewDocument,
  printPreviewRecord,
  patientId: editorPatientId,
  visitId: editorVisitId,
  operator,
  externalParams: editorExternalParams,
  host,
  ceEditorOptions,
  onPrintPreviewReady,
}

const editorCtx: AssessEditorCtx = {
  formConfig,
  formDocument,
  formRecord,
  formKey,
  formRef,
  formRenderError,
  formNotice,
  clearFormNotice,
  interactionMode,
  activeRecordId,
  sheetHasScores,
  liveScore,
  editorLoading,
  saving,
  patientId: editorPatientId,
  visitId: editorVisitId,
  operator,
  externalParams: editorExternalParams,
  host,
  ceEditorOptions,
  openPrintPreview,
  saveDraft,
  saveArchive,
  onScoreChange,
}
</script>

<template>
  <div class="assess-root">
    <div class="assess-page">
      <AssessCatalogPanel :ctx="catalogCtx" />
      <AssessEditorPane :ctx="editorCtx" />
    </div>

    <AssessPrintPreview :ctx="previewCtx" />

    <AssessMeasurePromptModal
      v-model:show="measurePromptVisible"
      v-model:selected-codes="selectedMeasureCodes"
      v-model:freq-by-code="measureFreqByCode"
      v-model:generate-count-by-code="measureGenerateCountByCode"
      :prompt="measurePrompt"
      :applying="applyingMeasures"
      @confirm="confirmMeasurePrompt"
      @skip="skipMeasurePrompt"
      @update:show="(v) => { if (!v) closeMeasurePrompt() }"
    />
  </div>
</template>

<style scoped src="./BedSheetAssessView.css"></style>
