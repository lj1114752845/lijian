<script setup lang="ts">
import { ref } from 'vue'
import {
  NButton,
  NCheckbox,
  NDataTable,
  NDrawer,
  NDrawerContent,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
} from 'naive-ui'
import type { FormInst } from 'naive-ui'
import type { SheetItem, SheetItemOption } from '../../api/sheet'
import { useSheetItemOptions } from './useSheetItemOptions'

const props = defineProps<{
  sheetCode: string
  sheetName: string
  reloadItems: () => void
}>()

/** 选项表单 ref：模板 ref 按名字绑定，须在本组件声明 */
const optionFormRef = ref<FormInst | null>(null)

const {
  showOptionsDrawer,
  optionsLoading,
  options,
  optionsContext,
  optionColumns,
  showOptionForm,
  optionSaving,
  editingOptionId,
  optionForm,
  optionRules,
  openOptionsDrawer,
  openCreateOption,
  submitOption,
} = useSheetItemOptions({
  formRef: optionFormRef,
  sheetCode: () => props.sheetCode,
  reloadItems: () => props.reloadItems(),
})

function open(row: SheetItem) {
  void openOptionsDrawer(row)
}

/** 文书项被删除后，若抽屉正展示该项则收起 */
function closeIfItem(code: string) {
  if (optionsContext.itemCode === code) {
    showOptionsDrawer.value = false
  }
}

function close() {
  showOptionsDrawer.value = false
}

defineExpose({ open, closeIfItem, close })
</script>

<template>
  <!-- 静态选项：嵌在文书项内容区内的底部抽屉 -->
  <NDrawer
    v-model:show="showOptionsDrawer"
    to="#sheet-items-host"
    placement="bottom"
    :height="360"
    resizable
    :trap-focus="false"
    :block-scroll="false"
  >
    <NDrawerContent
      :title="`静态选项 · ${optionsContext.itemCaption}（${optionsContext.itemCode}）`"
      closable
      :native-scrollbar="false"
    >
      <div class="drawer-body">
        <div class="toolbar">
          <span class="muted">{{ props.sheetName }}</span>
          <NButton type="primary" @click="openCreateOption">新增选项</NButton>
        </div>
        <NDataTable
          :loading="optionsLoading"
          :columns="optionColumns"
          :data="options"
          :row-key="(row: SheetItemOption) => row.id"
          flex-height
          class="drawer-table"
        />
      </div>
    </NDrawerContent>
  </NDrawer>

  <!-- 选项表单 -->
  <NModal
    v-model:show="showOptionForm"
    preset="dialog"
    :title="editingOptionId ? '编辑选项' : '新增选项'"
    positive-text="保存"
    negative-text="取消"
    :loading="optionSaving"
    @positive-click="submitOption"
  >
    <NForm
      ref="optionFormRef"
      :model="optionForm"
      :rules="optionRules"
      label-placement="left"
      label-width="90"
      label-align="right"
    >
      <NFormItem label="编码" path="value">
        <NInput v-model:value="optionForm.value" />
      </NFormItem>
      <NFormItem label="显示名" path="text">
        <NInput v-model:value="optionForm.text" />
      </NFormItem>
      <NFormItem label="父节点">
        <NInput v-model:value="optionForm.parent" placeholder="树选项填父 value，可选" />
      </NFormItem>
      <NFormItem label="排序">
        <NInputNumber v-model:value="optionForm.sortOrder" :min="0" :step="10" class="num" />
      </NFormItem>
      <NFormItem label="加权分">
        <NInputNumber v-model:value="optionForm.weightedScore" class="num" />
      </NFormItem>
      <NFormItem label="标志">
        <div class="ext-row">
          <NCheckbox v-model:checked="optionForm.isDefault">默认选中</NCheckbox>
          <NCheckbox v-model:checked="optionForm.allowAdditional">允许补充</NCheckbox>
        </div>
      </NFormItem>
    </NForm>
  </NModal>
</template>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-shrink: 0;
}

.muted {
  color: var(--color-text-muted);
  font-size: 13px;
}

.drawer-body {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 240px;
  gap: 12px;
}

.drawer-table {
  flex: 1;
  min-height: 0;
}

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
