<script setup lang="ts">
import { computed, defineAsyncComponent, ref, shallowRef } from 'vue'
import { NModal, NScrollbar, NSpin, useMessage } from 'naive-ui'
import type { CeSheetFormHost } from '@sheet/ce-gui'
import type { RecordData, SheetConfigData } from '@sheet/core'
import {
  fillRecordCeDocument,
  RECORD_CE_EDITOR_OPTIONS,
  recordPreviewColumnsFromConfig,
  resolveRecordCeDocumentForDesigner,
} from '../../sheet/recordCePreview'
import { resolvePrintDocument } from '../../sheet/printHeader'
import { loadCePageMargins, withCePageMargins } from '../../sheet/cePageOptions'
import NurseLoading from '../../components/NurseLoading.vue'

const CeSheetForm = defineAsyncComponent(async () => {
  await import('@sheet/ce-gui/style.css')
  const m = await import('@sheet/ce-gui')
  return m.CeSheetForm
})

const props = defineProps<{
  formConfig: SheetConfigData | null
  tableRows: RecordData[]
  recordCeBase: unknown
  selectedSheetCode: string
  patientId: string
  visitId: string
  operator: { code?: string | null; name?: string | null }
  externalParams: Record<string, unknown>
  previewHost: CeSheetFormHost
}>()

const message = useMessage()

const showPreviewModal = ref(false)
const previewDocKey = ref(0)
const previewDocument = shallowRef<unknown>({ main: [] })
const previewLoading = ref(false)
const previewEditorOptions = shallowRef<Record<string, unknown>>({ ...RECORD_CE_EDITOR_OPTIONS })

const previewColumns = computed(() =>
  props.formConfig ? recordPreviewColumnsFromConfig(props.formConfig) : [],
)

async function openRecordPreview() {
  if (!props.formConfig) {
    message.warning('请先选择文书并查询')
    return
  }
  previewLoading.value = true
  showPreviewModal.value = true
  try {
    const margins = await loadCePageMargins()
    previewEditorOptions.value = withCePageMargins(RECORD_CE_EDITOR_OPTIONS, margins)
    const base =
      props.recordCeBase ??
      resolveRecordCeDocumentForDesigner(null, props.formConfig.name, props.formConfig.items)
    const bodyDoc = fillRecordCeDocument(base, previewColumns.value, props.tableRows)
    previewDocument.value = resolvePrintDocument(bodyDoc, {
      ...props.externalParams,
      SheetName: props.formConfig.name || '',
    })
    previewDocKey.value += 1
  } catch (e) {
    message.error(e instanceof Error ? e.message : '打开记录预览失败')
    showPreviewModal.value = false
  } finally {
    previewLoading.value = false
  }
}

function bumpPreviewKey() {
  previewDocKey.value += 1
}

defineExpose({ openRecordPreview, bumpPreviewKey })
</script>

<template>
  <NModal
    v-model:show="showPreviewModal"
    preset="card"
    class="record-preview-modal"
    :title="`记录预览 · ${formConfig?.name || selectedSheetCode || ''}`"
    style="width: min(96vw, 1280px)"
    :bordered="false"
    :segmented="{ content: true }"
    display-directive="if"
    :content-style="{ padding: '0', background: 'var(--color-page)' }"
  >
    <NSpin :show="previewLoading" class="preview-modal-spin" :rotate="false" :size="72">
      <template #icon><NurseLoading :size="72" text="" bare /></template>
      <template #description>加载中…</template>
      <!-- 固定视口高度，否则 NScrollbar 无法纵向滚；CE canvas 会吞滚轮故预览禁 pointer -->
      <NScrollbar
        class="preview-modal-scroll"
        x-scrollable
        trigger="hover"
        :style="{ height: 'calc(90vh - 56px)', maxHeight: 'calc(90vh - 56px)' }"
      >
        <div class="preview-modal-inner">
          <CeSheetForm
            v-if="formConfig && showPreviewModal && !previewLoading"
            :key="`rec-prev-${previewDocKey}-${selectedSheetCode}`"
            :config="formConfig"
            :document="previewDocument"
            :record="null"
            :patient-id="patientId || undefined"
            :visit-id="visitId || undefined"
            :operator="operator"
            :external-params="externalParams"
            :host="previewHost"
            :editor-options="previewEditorOptions"
            interaction-mode="readonly"
            ce-presentation="print"
          />
        </div>
      </NScrollbar>
    </NSpin>
  </NModal>
</template>

<style scoped>
.preview-modal-spin {
  background: var(--color-page);
}

.preview-modal-spin :deep(.n-spin-container),
.preview-modal-spin :deep(.n-spin-content) {
  background: var(--color-page);
}

.preview-modal-scroll {
  background: var(--color-page);
}

.preview-modal-inner {
  padding: 16px 12px 24px;
  display: flex;
  justify-content: center;
  align-items: flex-start;
  width: max-content;
  min-width: 100%;
  box-sizing: border-box;
  background: var(--color-page);
}

/* 白纸相对灰蓝桌面可辨 */
.preview-modal-inner :deep(.sheet-ce-shell__paper) {
  box-shadow: 0 1px 6px rgba(15, 40, 60, 0.14);
}

/* 纸面预览不需点选 canvas，避免吞掉滚轮导致弹窗内滚不动 */
.preview-modal-inner :deep(canvas) {
  pointer-events: none;
}
</style>

<!-- Modal 传送到 body：限高 + 保证滚动条容器吃满视口高度 -->
<style>
.record-preview-modal.n-card,
.n-modal .record-preview-modal {
  max-height: 90vh !important;
  overflow: hidden !important;
}
.record-preview-modal .n-card__content {
  overflow: hidden !important;
  padding: 0 !important;
}
.record-preview-modal .preview-modal-scroll.n-scrollbar {
  height: calc(90vh - 56px) !important;
  max-height: calc(90vh - 56px) !important;
}
.record-preview-modal .preview-modal-inner canvas {
  pointer-events: none !important;
}
</style>
