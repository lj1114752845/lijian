<script setup lang="ts">
import { NButton, NDataTable, NForm, NFormItem, NInput, NModal, NSpace, type DataTableColumns } from 'naive-ui'
import type { QcCheckAssigneeTpl } from '../../api/check'

const saveShow = defineModel<boolean>('saveShow', { required: true })
const manageShow = defineModel<boolean>('manageShow', { required: true })
const saveTplName = defineModel<string>('saveTplName', { required: true })
const saveTplRemark = defineModel<string>('saveTplRemark', { required: true })

defineProps<{
  savingTpl: boolean
  tpls: QcCheckAssigneeTpl[]
  tplColumns: DataTableColumns<QcCheckAssigneeTpl>
}>()

const emit = defineEmits<{
  submitSave: []
}>()
</script>

<template>
  <NModal
    v-model:show="saveShow"
    preset="card"
    title="存为病区执行人模板"
    style="width: 420px"
    :mask-closable="false"
  >
    <NForm label-placement="left" label-width="72" require-mark-placement="right">
      <NFormItem label="名称" required>
        <NInput v-model:value="saveTplName" maxlength="100" placeholder="如：全院卫生默认执行人" />
      </NFormItem>
      <NFormItem label="备注">
        <NInput v-model:value="saveTplRemark" maxlength="500" placeholder="可选" />
      </NFormItem>
    </NForm>
    <template #footer>
      <NSpace justify="end">
        <NButton @click="saveShow = false">取消</NButton>
        <NButton type="primary" :loading="savingTpl" @click="emit('submitSave')">保存</NButton>
      </NSpace>
    </template>
  </NModal>

  <NModal v-model:show="manageShow" preset="card" title="病区执行人模板" style="width: 560px">
    <NDataTable
      :columns="tplColumns"
      :data="tpls"
      :row-key="(r: QcCheckAssigneeTpl) => r.id"
      :bordered="false"
      size="small"
      :max-height="360"
    />
  </NModal>
</template>
