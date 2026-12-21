import { computed, ref, shallowRef, type Ref } from 'vue'
import { useDialog, useMessage } from 'naive-ui'
import type { RecordData, SheetConfigData } from '@sheet/core'
import { configHasWeightedScores, fillPlaceholders } from '@sheet/core'
import { normalizeCeDocument } from '../../sheet/ceDocument'
import {
  captureSheetEditorIdentity,
  isSameSheetEditorPatient,
  type SheetEditorIdentity,
} from '../../sheet/editorIdentity'
import { getSheetLookupConfig } from '../../api/lookup'
import {
  deleteSheetAssessment,
  openSheetAssessment,
  type SheetAssessmentSummary,
} from '../../api/sheetAssessments'

type FormApi = {
  ready?: boolean
  engine?: {
    exportJSON: (options?: { changedOnly?: boolean }) => RecordData
    clearChanged: () => void
    validateAll: () => Promise<{ valid: boolean; errors: Record<string, string[]> }>
    setFieldValue: (
      fieldCode: string,
      value: string | null,
      text?: string | null,
      additionalText?: string | null,
    ) => Promise<void>
    getFieldValue: (fieldCode: string) => {
      value: string | null
      text: string | null
      additionalText: string | null
      score: number
    }
  }
  exportJSON?: (options?: { changedOnly?: boolean }) => Promise<RecordData>
  validateAll?: () => Promise<{ valid: boolean; errors: Record<string, string[]> }>
  clearChanged?: () => void
}

export function useAssessEditor(deps: {
  patientId: Ref<string>
  visitId: Ref<string>
  cureNo: Ref<string>
  externalParams: Ref<Record<string, unknown>>
  leftTab: Ref<'catalog' | 'history'>
  historySelectedId: Ref<string | null>
  loadHistory: () => void | Promise<void>
  confirmDialog: (message: string) => Promise<boolean>
}) {
  const message = useMessage()
  const dialog = useDialog()

  const editorIdentity = shallowRef<SheetEditorIdentity | null>(null)
  const editorPatientId = computed(() => editorIdentity.value?.patientId ?? '')
  const editorVisitId = computed(() => editorIdentity.value?.visitId ?? '')
  const editorExternalParams = computed<Record<string, unknown>>(
    () => editorIdentity.value?.externalParams ?? {},
  )

  const interactionMode = ref<'edit' | 'disabled'>('edit')
  const editorLoading = ref(false)
  const saving = ref(false)
  const formConfig = ref<SheetConfigData | null>(null)
  const formDocument = shallowRef<unknown>({ main: [] })
  const formRecord = ref<RecordData | null>(null)
  const formKey = ref(0)
  const formRef = ref<FormApi | null>(null)
  const formRenderError = ref<string | null>(null)
  const formNotice = ref<string | null>(null)
  const activeSheetCode = ref('')
  const activeRecordId = ref<string | null>(null)
  const liveScore = ref<number | null>(null)
  const sheetHasScores = computed(() => configHasWeightedScores(formConfig.value))

  let openGen = 0

  function captureEditorIdentity(): SheetEditorIdentity {
    return captureSheetEditorIdentity({
      patientId: deps.patientId.value,
      visitId: deps.visitId.value,
      cureNo: deps.cureNo.value,
      externalParams: deps.externalParams.value,
    })
  }

  function composeFormDocument(raw: unknown, sheetName: string, identity: SheetEditorIdentity): unknown {
    return fillPlaceholders(normalizeCeDocument(raw), {
      ...identity.externalParams,
      SheetName: sheetName || '',
    })
  }

  function hasUnsavedEditor(): boolean {
    if (!formConfig.value || interactionMode.value !== 'edit') return false
    const details = formRef.value?.engine?.exportJSON({ changedOnly: true })?.details || {}
    if (activeRecordId.value) return Object.keys(details).length > 0
    return Object.values(details).some(
      (cell) =>
        String(cell?.value ?? '').trim() !== '' ||
        String(cell?.text ?? '').trim() !== '' ||
        String(cell?.additionalText ?? '').trim() !== '',
    )
  }

  async function confirmDiscardEditor(): Promise<boolean> {
    if (!hasUnsavedEditor()) return true
    return deps.confirmDialog('当前文书有未保存内容，继续操作将丢弃这些内容。是否继续？')
  }

  function clearEditor() {
    openGen += 1
    editorLoading.value = false
    saving.value = false
    editorIdentity.value = null
    formConfig.value = null
    formDocument.value = { main: [] }
    formRecord.value = null
    formRenderError.value = null
    formNotice.value = null
    activeSheetCode.value = ''
    activeRecordId.value = null
    deps.historySelectedId.value = null
    interactionMode.value = 'edit'
    liveScore.value = null
  }

  function onScoreChange(score: number | null) {
    liveScore.value = score == null || Number.isNaN(Number(score)) ? null : Number(score)
  }

  async function startNew(sheetCode: string) {
    const code = sheetCode.trim()
    if (!code) return
    if (!deps.cureNo.value) {
      message.warning('请先选择病人')
      return
    }
    if (!deps.patientId.value) {
      message.warning('当前病人缺少患者主索引，无法新建文书')
      return
    }
    const identity = captureEditorIdentity()
    const gen = ++openGen
    if (!(await confirmDiscardEditor())) return
    if (gen !== openGen) return
    editorLoading.value = true
    deps.leftTab.value = 'catalog'
    interactionMode.value = 'edit'
    deps.historySelectedId.value = null
    try {
      const cfg = await getSheetLookupConfig(code)
      if (gen !== openGen) return
      if (!cfg?.items?.length) {
        message.error('文书模板无表单项，无法打开')
        return
      }
      editorIdentity.value = identity
      activeSheetCode.value = cfg.code
      activeRecordId.value = null
      formRecord.value = null
      formRenderError.value = null
      formNotice.value = null
      liveScore.value = 0
      formConfig.value = cfg as unknown as SheetConfigData
      formDocument.value = composeFormDocument(cfg.ceDocument, cfg.name, identity)
      formKey.value += 1
      message.success(`已打开：${cfg.name || code}`)
    } catch (e) {
      if (gen !== openGen) return
      message.error(e instanceof Error ? e.message : '打开文书失败')
    } finally {
      if (gen === openGen) editorLoading.value = false
    }
  }

  function confirmDeleteDraft(row: SheetAssessmentSummary) {
    dialog.warning({
      title: '删除草稿',
      content: `确定删除草稿「${row.sheetName || row.sheetCode}」？删除后不可恢复。`,
      positiveText: '删除',
      negativeText: '取消',
      onPositiveClick: async () => {
        try {
          await deleteSheetAssessment(row.id)
          message.success('草稿已删除')
          if (activeRecordId.value === row.id) clearEditor()
          await deps.loadHistory()
        } catch (e) {
          message.error(e instanceof Error ? e.message : '删除草稿失败')
        }
      },
    })
  }

  function resolveHistoryIdentity(row: SheetAssessmentSummary): SheetEditorIdentity | null {
    const rowPatient = {
      patientId: row.patientId.trim(),
      visitId: (row.visitId ?? '').trim(),
      cureNo: row.cureNo.trim(),
    }
    const current = captureEditorIdentity()
    if (isSameSheetEditorPatient(rowPatient, current)) return current
    if (isSameSheetEditorPatient(rowPatient, editorIdentity.value)) return editorIdentity.value
    if (!current.patientId && !current.visitId && current.cureNo === rowPatient.cureNo) {
      return captureSheetEditorIdentity({ ...rowPatient, externalParams: current.externalParams })
    }
    return null
  }

  async function openHistoryRow(row: SheetAssessmentSummary) {
    const identity = resolveHistoryIdentity(row)
    if (!identity) {
      message.warning('评估记录与当前病人不一致，无法打开')
      return
    }
    const gen = ++openGen
    if (!(await confirmDiscardEditor())) return
    if (gen !== openGen) return
    editorLoading.value = true
    deps.historySelectedId.value = row.id
    try {
      const [rec, cfg] = await Promise.all([
        openSheetAssessment(row.id),
        getSheetLookupConfig(row.sheetCode),
      ])
      if (gen !== openGen) return
      if (!cfg?.items?.length) {
        message.error('文书模板无表单项')
        return
      }
      if (
        !isSameSheetEditorPatient(identity, {
          patientId: rec.patientId,
          visitId: rec.visitId ?? '',
          cureNo: rec.cureNo,
        })
      ) {
        message.error('评估记录病人信息不一致，无法打开')
        return
      }
      editorIdentity.value = identity
      const isDraft = row.status === 1
      interactionMode.value = isDraft ? 'edit' : 'disabled'
      activeSheetCode.value = rec.sheetCode
      activeRecordId.value = rec.id
      formRenderError.value = null
      formNotice.value = null
      formConfig.value = cfg as unknown as SheetConfigData
      formDocument.value = composeFormDocument(cfg.ceDocument, cfg.name, identity)
      formRecord.value = {
        record: {
          id: rec.id as unknown as number,
          sheetCode: rec.sheetCode,
          patientId: rec.patientId,
          visitId: rec.visitId,
          recordTime: rec.recordTime,
          submitTime: rec.submitTime,
          score: rec.score,
          status: rec.status,
          signerId: rec.signerId,
          signerName: rec.signerName,
          signTime: rec.signTime,
        },
        details: rec.details as RecordData['details'],
      }
      liveScore.value = rec.score == null ? 0 : Number(rec.score)
      formKey.value += 1
      message.success(isDraft ? `继续填写：${cfg.name || row.sheetCode}` : `预览：${cfg.name || row.sheetCode}`)
    } catch (e) {
      if (gen !== openGen) return
      message.error(e instanceof Error ? e.message : '打开评估单失败')
    } finally {
      if (gen === openGen) editorLoading.value = false
    }
  }

  return {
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
  }
}
