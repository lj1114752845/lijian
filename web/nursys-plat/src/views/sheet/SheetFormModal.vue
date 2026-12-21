<script setup lang="ts">
/**
 * 文书新建 / 编辑弹窗：持有 useSheetForm，列表操作通过 expose 调起。
 */
import { ref } from 'vue'
import {
  NCheckbox,
  NDivider,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NSelect,
} from 'naive-ui'
import type { FormInst, SelectOption } from 'naive-ui'
import { useSheetForm } from './useSheetForm'

const props = defineProps<{
  categoryOptions: SelectOption[]
  reload: () => void
  onDeleted?: (code: string) => void | Promise<void>
}>()

const sheetFormRef = ref<FormInst | null>(null)

const {
  showSheetForm,
  sheetSaving,
  editingSheet,
  sheetForm,
  sheetRules,
  openCreateSheet,
  openEditSheet,
  submitSheet,
  toggleSheetStatus,
  removeSheet,
} = useSheetForm({
  formRef: sheetFormRef,
  reload: () => props.reload(),
  onDeleted: (code) => props.onDeleted?.(code),
})

defineExpose({
  openCreateSheet,
  openEditSheet,
  toggleSheetStatus,
  removeSheet,
})
</script>

<template>
  <NModal
    v-model:show="showSheetForm"
    preset="dialog"
    :title="editingSheet ? '编辑文书' : '新建文书'"
    positive-text="保存"
    negative-text="取消"
    :loading="sheetSaving"
    @positive-click="submitSheet"
  >
    <NForm
      ref="sheetFormRef"
      :model="sheetForm"
      :rules="sheetRules"
      label-placement="left"
      label-width="90"
      label-align="right"
    >
      <NFormItem label="编码" path="code">
        <NInput
          v-model:value="sheetForm.code"
          :disabled="editingSheet != null"
          placeholder="如 NURSE_ASSESS"
        />
      </NFormItem>
      <NFormItem label="名称" path="name">
        <NInput v-model:value="sheetForm.name" />
      </NFormItem>
      <NFormItem label="分类" path="category">
        <NSelect
          :value="sheetForm.category || null"
          :options="categoryOptions"
          filterable
          :placeholder="`必填；是否进护理记录/评估见“可见性”`"
          @update:value="(v: string | null) => (sheetForm.category = v || '')"
        />
      </NFormItem>
      <NFormItem label="排序">
        <NInputNumber v-model:value="sheetForm.sortOrder" :min="0" :step="10" class="num" />
      </NFormItem>
      <NFormItem label="标签">
        <NInput v-model:value="sheetForm.tags" placeholder="逗号分隔，可选" />
      </NFormItem>
      <NFormItem label="可见性">
        <div class="ext-row">
          <NCheckbox v-model:checked="sheetForm.recordVisible">记录可见</NCheckbox>
          <NCheckbox v-model:checked="sheetForm.assessHidden">评估隐藏</NCheckbox>
        </div>
      </NFormItem>
      <NDivider title-placement="left">扩展属性</NDivider>
      <NFormItem label="扩展">
        <div class="ext-row">
          <NCheckbox v-model:checked="sheetForm.hideUnderlineInPreview">预览隐藏下划线</NCheckbox>
        </div>
      </NFormItem>
    </NForm>
  </NModal>
</template>

<style scoped>
.num {
  width: 160px;
}

.ext-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px 16px;
  width: 100%;
}
</style>
