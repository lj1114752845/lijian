<script setup lang="ts">
/**
 * 文书模板导入弹窗（粘贴 JSON → 冲突改码 → 确认导入）。
 * 导出本页/按编码导出通过 expose 提供给列表工具栏。
 */
import { computed, h, type Ref } from 'vue'
import { NButton, NDataTable, NInput, NModal, NSpace, NTag } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import type { SheetSummary } from '../../api/sheet'
import { useSheetTransfer, type ImportRemapRow } from './useSheetTransfer'

const props = defineProps<{
  getSummaries: () => SheetSummary[]
  pageNo: () => number
  reload: () => void
}>()

const summaries = computed(() => props.getSummaries()) as unknown as Ref<SheetSummary[]>

const {
  exporting,
  importOpen,
  importText,
  importing,
  importStep,
  importChecking,
  importRows,
  onExportCodes,
  onExportPage,
  openImport,
  closeImport,
  backToPaste,
  pasteIntoImport,
  onImportFileChange,
  onImportConfirm,
  resetImportState,
} = useSheetTransfer({
  summaries,
  pageNo: () => props.pageNo(),
  reload: () => props.reload(),
})

const importRemapColumns = computed<DataTableColumns<ImportRemapRow>>(() => [
  {
    title: '原编码',
    key: 'originalCode',
    width: 140,
    ellipsis: { tooltip: true },
  },
  {
    title: '名称',
    key: 'name',
    ellipsis: { tooltip: true },
  },
  {
    title: '状态',
    key: 'conflict',
    width: 100,
    render: (row) => {
      const blocked =
        !!row.hint || (row.conflict && row.importCode.trim() === row.originalCode)
      return h(
        NTag,
        { size: 'small', type: blocked ? 'error' : 'success', bordered: false },
        { default: () => (blocked ? '需改码' : '可用') },
      )
    },
  },
  {
    title: '导入编码',
    key: 'importCode',
    width: 200,
    render: (row) =>
      h(NInput, {
        value: row.importCode,
        size: 'small',
        status: row.hint ? 'error' : undefined,
        placeholder: row.conflict ? '请输入新编码' : '编码',
        onUpdateValue: (v: string) => {
          row.importCode = v
          row.hint = ''
        },
      }),
  },
  {
    title: '说明',
    key: 'hint',
    ellipsis: { tooltip: true },
    render: (row) =>
      h('span', { class: row.hint ? 'import-hint-err' : 'muted' }, row.hint || (row.conflict ? '' : '—')),
  },
])

defineExpose({
  exporting,
  onExportCodes,
  onExportPage,
  openImport,
})
</script>

<template>
  <NModal
    v-model:show="importOpen"
    preset="card"
    :title="importStep === 'paste' ? '导入文书模板（JSON）' : '确认导入编码'"
    style="width: min(860px, 96vw)"
    :mask-closable="false"
    @after-leave="resetImportState"
  >
    <template v-if="importStep === 'paste'">
      <p class="muted import-hint">
        粘贴或选择导出的 JSON。下一步会检查编码是否与库中冲突；冲突须改成新编码后才能导入（一码一行）。
      </p>
      <NSpace style="margin-bottom: 8px">
        <NButton size="small" @click="pasteIntoImport">从剪贴板粘贴</NButton>
        <label class="file-btn">
          <input type="file" accept="application/json,.json" hidden @change="onImportFileChange" />
          <NButton size="small" tag="span">选择文件</NButton>
        </label>
      </NSpace>
      <NInput
        v-model:value="importText"
        type="textarea"
        :rows="14"
        placeholder='{"format":"lijian.sheet-template","formatVersion":1,"sheets":[...]}'
        class="import-json"
      />
    </template>
    <template v-else>
      <p class="muted import-hint">
        标红行表示编码已在库中占用，请在「导入编码」中改成新编码；全部可用后再导入。TableSheet
        子文书编码会随改码一并替换。
      </p>
      <NDataTable
        size="small"
        :columns="importRemapColumns"
        :data="importRows"
        :row-key="(row: ImportRemapRow) => row.key"
        :max-height="420"
        :bordered="true"
      />
    </template>
    <template #footer>
      <NSpace justify="end">
        <NButton v-if="importStep === 'remap'" :disabled="importing" @click="backToPaste">
          上一步
        </NButton>
        <NButton :disabled="importing || importChecking" @click="closeImport">取消</NButton>
        <NButton type="primary" :loading="importing || importChecking" @click="onImportConfirm">
          {{ importStep === 'paste' ? '检查编码' : '确认导入' }}
        </NButton>
      </NSpace>
    </template>
  </NModal>
</template>

<style scoped>
.muted {
  color: var(--color-text-muted);
  font-size: 13px;
}

.import-hint-err {
  color: var(--color-error);
  font-size: 12px;
}

.import-hint {
  margin: 0 0 10px;
  line-height: 1.45;
}

.file-btn {
  display: inline-flex;
  cursor: pointer;
}

.import-json {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}
</style>
