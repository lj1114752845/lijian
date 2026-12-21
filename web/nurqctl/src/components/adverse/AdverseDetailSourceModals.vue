<script setup lang="ts">
import {
  NDescriptions,
  NDescriptionsItem,
  NDrawer,
  NDrawerContent,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NScrollbar,
  NSpin,
} from 'naive-ui'
import type { RecordData, SheetConfigData } from '@sheet/core'
import { CeSheetForm, type CeSheetFormHost } from '@sheet/ce-gui'
import { SheetForm } from '@sheet/dom-gui'
import '@sheet/ce-gui/style.css'
import '@sheet/dom-gui/style.css'
import type { AdverseSourceSheet } from '../../api/adverse'

const returnShow = defineModel<boolean>('returnShow', { required: true })
const returnComment = defineModel<string>('returnComment', { required: true })
const sourceShow = defineModel<boolean>('sourceShow', { required: true })
const evidenceShow = defineModel<boolean>('evidenceShow', { required: true })

defineProps<{
  saving: boolean
  sourceLoading: boolean
  source: AdverseSourceSheet | null
  sourceFormConfig: SheetConfigData | null
  sourceFormDocument: unknown
  sourceFormRecord: RecordData | null
  sourceFormKey: number
  sourceFormError: string
  sourceTitle: string
  sourcePatientId: string | null
  sourceVisitId: string | null
  sourceExternalParams: Record<string, unknown>
  sourceUseCe: boolean
  sourceHost: CeSheetFormHost
  evidenceTitle: string
  evidenceConfig: SheetConfigData | null
  evidenceRecord: RecordData | null
  evidenceKey: number
  confirmReturn: () => boolean | Promise<boolean>
}>()
</script>

<template>
  <NModal
    v-model:show="returnShow"
    preset="dialog"
    title="退回事件"
    positive-text="确定退回"
    negative-text="取消"
    :positive-button-props="{ type: 'warning', loading: saving }"
    :mask-closable="!saving"
    :close-on-esc="!saving"
    @positive-click="confirmReturn"
  >
    <NForm label-placement="top" require-mark-placement="right" :show-feedback="false">
      <NFormItem label="处理意见" required>
        <NInput
          v-model:value="returnComment"
          type="textarea"
          :rows="3"
          placeholder="请填写退回原因"
          maxlength="1000"
          show-count
        />
      </NFormItem>
    </NForm>
  </NModal>
  <NDrawer
    v-model:show="sourceShow"
    placement="right"
    :width="'min(900px, 92vw)'"
    :mask-closable="!sourceLoading"
  >
    <NDrawerContent
      :title="sourceTitle"
      closable
      :native-scrollbar="false"
      body-content-style="height: 100%; display: flex; flex-direction: column; gap: 8px;"
    >
      <p class="fishbone-hint">
        只读原版发生报告（含院内加项）。台账摘要仍以本页上方字段为准，接单后不再被文书覆盖。
      </p>
      <NSpin :show="sourceLoading" class="source-spin" description="加载源文书…">
        <template v-if="sourceUseCe">
          <div v-if="sourceFormError" class="form-error">表单渲染失败：{{ sourceFormError }}</div>
          <NScrollbar class="source-scroll">
            <div class="source-inner">
              <CeSheetForm
                :key="`ae-src-${sourceFormKey}`"
                :config="sourceFormConfig!"
                :document="sourceFormDocument"
                :record="sourceFormRecord ?? undefined"
                :patient-id="sourcePatientId"
                :visit-id="sourceVisitId"
                :external-params="sourceExternalParams"
                :host="sourceHost"
                interaction-mode="disabled"
              />
            </div>
          </NScrollbar>
        </template>
        <template v-else-if="source && !sourceLoading">
          <p v-if="!source.available" class="fishbone-hint">
            {{ source.message || '无法打开源文书' }}
          </p>
          <NDescriptions v-else label-placement="left" :column="1" bordered size="small">
            <NDescriptionsItem
              v-for="item in source.items"
              :key="item.itemCode"
              :label="item.caption"
            >
              <div class="text-block">{{ item.displayValue }}</div>
            </NDescriptionsItem>
          </NDescriptions>
        </template>
      </NSpin>
    </NDrawerContent>
  </NDrawer>

  <NModal
    v-model:show="evidenceShow"
    preset="card"
    :title="evidenceTitle"
    style="width: 560px"
    :bordered="false"
    :segmented="{ content: true }"
  >
    <SheetForm
      v-if="evidenceConfig"
      :key="`ae-ev-${evidenceKey}`"
      :config="evidenceConfig"
      :record="evidenceRecord"
      interaction-mode="disabled"
    />
  </NModal>
</template>

<style scoped>
.fishbone-hint {
  margin: 0 0 10px;
  font-size: 12px;
  color: var(--color-text-muted);
}

.source-spin {
  flex: 1;
  min-height: 0;
}

.source-spin :deep(.n-spin-content) {
  background: var(--color-page);
}

.source-scroll {
  flex: 1;
  max-height: calc(100vh - 160px);
  background: var(--color-page);
}

.source-inner {
  display: flex;
  justify-content: center;
  box-sizing: border-box;
  min-height: 100%;
  padding: 16px 12px 24px;
  background: var(--color-page);
}

.source-inner :deep(.sheet-ce-shell),
.source-inner :deep(.sheet-ce-shell__paper),
.source-inner :deep(.sheet-ce-shell__editor-host) {
  width: max-content;
  max-width: none;
}

.source-inner :deep(.sheet-ce-shell__editor-host canvas) {
  max-width: none !important;
}

.form-error {
  margin: 0 0 8px;
  color: var(--color-error);
  font-size: 13px;
}

.text-block {
  white-space: pre-wrap;
  line-height: 1.6;
}
</style>
