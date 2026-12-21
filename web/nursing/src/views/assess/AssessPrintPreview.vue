<script setup lang="ts">
/**
 * 纸面预览（业务：按打印版式看这份评估长什么样）。
 * 预览文档由页面组装（占位符展开 + 默认页眉），本组件只管呈现。
 */
import { NDrawer, NDrawerContent, NScrollbar, NSpin } from 'naive-ui'
import { CeSheetForm } from '@sheet/ce-gui'
import NurseLoading from '../../components/NurseLoading.vue'
import type { AssessPreviewCtx } from './types'

const props = defineProps<{ ctx: AssessPreviewCtx }>()

const {
  showPrintPreview,
  formConfig,
  printPreviewLoading,
  printPreviewReady,
  printPreviewMountable,
  printPreviewKey,
  printPreviewDocument,
  printPreviewRecord,
  patientId,
  visitId,
  operator,
  externalParams,
  host,
  ceEditorOptions,
  onPrintPreviewReady,
} = props.ctx
</script>

<template>
  <NDrawer v-model:show="showPrintPreview" placement="right" width="56%">
    <NDrawerContent
      :title="`纸面预览 · ${formConfig?.name || ''}`"
      closable
      :native-scrollbar="false"
      body-content-style="height: 100%; display: flex; flex-direction: column;"
    >
      <NSpin :show="printPreviewLoading || !printPreviewReady" class="print-preview-spin" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
        <NScrollbar class="print-preview-scroll">
          <div class="print-preview-inner">
            <CeSheetForm
              v-if="formConfig && printPreviewMountable"
              :key="`print-${printPreviewKey}`"
              :config="formConfig"
              :document="printPreviewDocument"
              :record="printPreviewRecord ?? undefined"
              :patient-id="patientId || null"
              :visit-id="visitId || null"
              :operator="operator"
              :external-params="externalParams"
              :host="host"
              :editor-options="ceEditorOptions"
              interaction-mode="readonly"
              ce-presentation="print"
              @ready="onPrintPreviewReady"
            />
          </div>
        </NScrollbar>
      </NSpin>
    </NDrawerContent>
  </NDrawer>
</template>

<style scoped>
.print-preview-spin {
  flex: 1;
  min-height: 0;
  height: 100%;
}

.print-preview-spin :deep(.n-spin-container),
.print-preview-spin :deep(.n-spin-content) {
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.print-preview-scroll {
  flex: 1;
  min-height: 0;
}

.print-preview-inner {
  display: flex;
  justify-content: center;
  padding: 16px 12px 24px;
  background: var(--color-page);
  min-height: 100%;
  box-sizing: border-box;
}
</style>
