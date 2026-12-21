<script setup lang="ts">
import { ref } from 'vue'
import { NCard, NTabPane, NTabs } from 'naive-ui'
import type { SheetSummary } from '../api/sheet'
import SheetPreviewDesigner from './sheet/SheetPreviewDesigner.vue'
import SheetItemPanel from './sheet/SheetItemPanel.vue'
import SheetSummaryPane from './sheet/SheetSummaryPane.vue'
import SheetFormModal from './sheet/SheetFormModal.vue'
import SheetImportModal from './sheet/SheetImportModal.vue'

/** sheet | items */
const activeTab = ref<'sheet' | 'items'>('sheet')

/**
 * 两套 CE：文书版式（ce_document，竖版填表）+ 表格版式（recordCeDocument，横版表）。
 * 抽屉宽跟随对应纸面，并设最小宽——见 ./sheet/drawerWidth。
 */

const previewRef = ref<InstanceType<typeof SheetPreviewDesigner> | null>(null)
const itemPanelRef = ref<InstanceType<typeof SheetItemPanel> | null>(null)
const summaryPaneRef = ref<InstanceType<typeof SheetSummaryPane> | null>(null)
const formModalRef = ref<InstanceType<typeof SheetFormModal> | null>(null)
const importModalRef = ref<InstanceType<typeof SheetImportModal> | null>(null)

function reloadSummaries() {
  summaryPaneRef.value?.reload()
}

function getSummaries(): SheetSummary[] {
  return summaryPaneRef.value?.summaries ?? []
}

function summaryPageNo() {
  return summaryPaneRef.value?.pageNo() ?? 1
}

async function afterSheetDeleted(code: string) {
  await itemPanelRef.value?.afterSheetDeleted(code)
}

/** 从「文书」页进入「文书项」：切 Tab 并定位到该文书 */
async function goManageItems(row: SheetSummary) {
  activeTab.value = 'items'
  await itemPanelRef.value?.selectByCode(row.code, row.name)
}

/** 切到「文书项」时刷新文书下拉 */
async function onTabChange(name: string | number) {
  if (name === 'items') await itemPanelRef.value?.onActivate()
}

/** 「文书项」页的预览/版式入口：抽屉统一由 SheetPreviewDesigner 承载 */
function onItemPanelOpen(kind: 'form-preview' | 'form-designer' | 'table-preview' | 'table-designer') {
  const code = itemPanelRef.value?.selectedCode()
  if (!code) return
  if (kind === 'form-preview') previewRef.value?.openFormPreview(code)
  else if (kind === 'form-designer') previewRef.value?.openFormDesigner(code)
  else if (kind === 'table-preview') previewRef.value?.openTablePreview(code)
  else previewRef.value?.openTableDesigner(code)
}

function onExportCodes(codes: string[], nameHint: string) {
  void importModalRef.value?.onExportCodes(codes, nameHint)
}

function onExportPage() {
  void importModalRef.value?.onExportPage()
}
</script>

<template>
  <NCard :bordered="false" class="page page-fill page-fill--tabs" title="文书维护">
    <NTabs v-model:value="activeTab" class="tabs" @update:value="onTabChange">
      <NTabPane name="sheet" tab="文书" display-directive="show">
        <SheetSummaryPane
          ref="summaryPaneRef"
          :exporting="Boolean(importModalRef?.exporting)"
          @export-codes="onExportCodes"
          @export-page="onExportPage"
          @open-import="importModalRef?.openImport()"
          @open-create="formModalRef?.openCreateSheet()"
          @open-edit="(row) => formModalRef?.openEditSheet(row)"
          @toggle-status="(row) => formModalRef?.toggleSheetStatus(row)"
          @remove="(row) => formModalRef?.removeSheet(row)"
          @manage-items="goManageItems"
          @form-preview="(code) => previewRef?.openFormPreview(code)"
          @form-designer="(code) => previewRef?.openFormDesigner(code)"
          @table-preview="(code) => previewRef?.openTablePreview(code)"
          @table-designer="(code) => previewRef?.openTableDesigner(code)"
        />
      </NTabPane>

      <NTabPane name="items" tab="文书项" display-directive="show">
        <SheetItemPanel ref="itemPanelRef" @open="onItemPanelOpen" />
      </NTabPane>
    </NTabs>

    <SheetFormModal
      ref="formModalRef"
      :category-options="summaryPaneRef?.categoryOptions ?? []"
      :reload="reloadSummaries"
      :on-deleted="afterSheetDeleted"
    />

    <SheetPreviewDesigner ref="previewRef" />

    <SheetImportModal
      ref="importModalRef"
      :get-summaries="getSummaries"
      :page-no="summaryPageNo"
      :reload="reloadSummaries"
    />
  </NCard>
</template>

<style scoped>
.tabs {
  flex: 1;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
}

.tabs :deep(.n-tabs-nav) {
  flex-shrink: 0;
}

.tabs :deep(.n-tabs-pane-wrapper) {
  flex: 1;
  min-height: 0;
}

.tabs :deep(.n-tab-pane) {
  height: 100%;
}
</style>
