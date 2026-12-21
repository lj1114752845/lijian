import { computed, ref, shallowRef, type Ref } from 'vue'
import { useMessage } from 'naive-ui'
import type { RecordData, SheetConfigData } from '@sheet/core'
import type { SheetEditorIdentity } from '../../sheet/editorIdentity'
import { canMountPrintPreview, deferToNextPaint, shouldSkipPreviewOpen } from '../../sheet/printPreviewGate'
import { resolvePrintDocument } from '../../sheet/printHeader'

export function useAssessPrintPreview(deps: {
  editorIdentity: Ref<SheetEditorIdentity | null>
  formConfig: Ref<SheetConfigData | null>
  formDocument: Ref<unknown>
  formRecord: Ref<RecordData | null>
  activeRecordId: Ref<string | null>
  interactionMode: Ref<'edit' | 'disabled'>
  showPrintPreview: Ref<boolean>
  captureFormRecord: (
    overrides?: Partial<RecordData['record']> & { id?: string | number | null; status?: number | null },
  ) => Promise<RecordData | null>
}) {
  const message = useMessage()
  const printPreviewRecord = ref<RecordData | null>(null)
  const printPreviewKey = ref(0)
  const printPreviewDocument = shallowRef<unknown>({ main: [] })
  const printPreviewLoading = ref(false)
  const printPreviewReady = ref(false)
  let printPreviewReadyTimer: ReturnType<typeof setTimeout> | null = null

  const printPreviewMountable = computed(() =>
    canMountPrintPreview(!!deps.formConfig.value, deps.showPrintPreview.value, printPreviewLoading.value),
  )

  function onPrintPreviewReady() {
    printPreviewReady.value = true
    if (printPreviewReadyTimer) {
      clearTimeout(printPreviewReadyTimer)
      printPreviewReadyTimer = null
    }
  }

  async function openPrintPreview() {
    const identity = deps.editorIdentity.value
    const config = deps.formConfig.value
    const recordId = deps.activeRecordId.value
    const mode = deps.interactionMode.value
    if (!identity || !config) {
      message.warning('请先打开文书')
      return
    }
    if (shouldSkipPreviewOpen(printPreviewLoading.value)) return
    printPreviewLoading.value = true
    printPreviewReady.value = false
    deps.showPrintPreview.value = true
    try {
      await deferToNextPaint()
      if (deps.editorIdentity.value !== identity || deps.formConfig.value !== config) {
        deps.showPrintPreview.value = false
        printPreviewLoading.value = false
        return
      }
      const snap = await deps.captureFormRecord(
        recordId
          ? {
              id: recordId as unknown as number,
              status: mode === 'disabled' ? 2 : 1,
            }
          : undefined,
      )
      if (deps.editorIdentity.value !== identity || deps.formConfig.value !== config) {
        deps.showPrintPreview.value = false
        printPreviewLoading.value = false
        return
      }
      printPreviewRecord.value = snap ?? deps.formRecord.value
      printPreviewDocument.value = resolvePrintDocument(deps.formDocument.value, {
        ...identity.externalParams,
        SheetName: config.name || '',
      })
      printPreviewKey.value += 1
      printPreviewLoading.value = false
      if (printPreviewReadyTimer) clearTimeout(printPreviewReadyTimer)
      printPreviewReadyTimer = setTimeout(() => {
        printPreviewReady.value = true
      }, 15000)
    } catch (e) {
      message.error(e instanceof Error ? e.message : '打开纸面预览失败')
      deps.showPrintPreview.value = false
      printPreviewLoading.value = false
    }
  }

  function dispose() {
    if (printPreviewReadyTimer) clearTimeout(printPreviewReadyTimer)
    printPreviewReadyTimer = null
  }

  return {
    printPreviewRecord,
    printPreviewKey,
    printPreviewDocument,
    printPreviewLoading,
    printPreviewReady,
    printPreviewMountable,
    openPrintPreview,
    onPrintPreviewReady,
    dispose,
  }
}
