<script setup lang="ts">
import {
  NButton,
  NDatePicker,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NSelect,
  NSpace,
  type SelectOption,
} from 'naive-ui'
import type { PlanTargetRow } from '../../views/qc/usePlanForm'

export type CheckPlanFormModel = {
  checklistId: number | null
  title: string
  plannedDate: string | null
  remark: string
  targets: PlanTargetRow[]
}

const show = defineModel<boolean>('show', { required: true })
const applyTplId = defineModel<number | null>('applyTplId', { required: true })

defineProps<{
  planForm: CheckPlanFormModel
  saving: boolean
  checklistOptions: SelectOption[]
  tplOptions: SelectOption[]
  wardOptionsForRow: (row: PlanTargetRow) => SelectOption[]
}>()

const emit = defineEmits<{
  applyTpl: [id: number | null]
  saveTpl: []
  manageTpl: []
  addTarget: []
  removeTarget: [key: number]
  targetWardChange: [row: PlanTargetRow, wardCode: string | null]
  submit: []
}>()
</script>

<template>
  <NModal
    v-model:show="show"
    preset="card"
    title="新建检查计划"
    style="width: 720px"
    :mask-closable="false"
  >
    <NForm label-placement="left" label-width="88" require-mark-placement="right">
      <NFormItem label="检查表" required>
        <NSelect
          v-model:value="planForm.checklistId"
          :options="checklistOptions"
          filterable
          placeholder="选择检查表"
        />
      </NFormItem>
      <NFormItem label="标题" required>
        <NInput v-model:value="planForm.title" maxlength="200" placeholder="如：全院卫生检查" />
      </NFormItem>
      <NFormItem label="计划日" required>
        <NDatePicker
          v-model:formatted-value="planForm.plannedDate"
          value-format="yyyy-MM-dd"
          type="date"
          clearable
          style="width: 100%"
        />
      </NFormItem>
      <NFormItem label="下发病区" required>
        <div class="target-block">
          <div class="target-toolbar">
            <NSelect
              :value="applyTplId"
              :options="tplOptions"
              clearable
              filterable
              placeholder="套用模板"
              style="width: 220px"
              size="small"
              @update:value="(v) => emit('applyTpl', v)"
            />
            <NButton size="small" @click="emit('saveTpl')">存为模板</NButton>
            <NButton size="small" quaternary @click="emit('manageTpl')">管理模板</NButton>
            <div class="target-toolbar-spacer" />
            <NButton size="small" type="primary" secondary @click="emit('addTarget')">添加病区</NButton>
          </div>
          <div v-for="row in planForm.targets" :key="row.key" class="target-row">
            <div class="target-field" style="flex: 1.1">
              <div class="target-field-label"><span class="req">*</span>病区</div>
              <NSelect
                :value="row.wardCode"
                :options="wardOptionsForRow(row)"
                filterable
                clearable
                placeholder="选择病区"
                @update:value="(v) => emit('targetWardChange', row, v)"
              />
            </div>
            <div class="target-field" style="flex: 1">
              <div class="target-field-label"><span class="req">*</span>执行人</div>
              <NSelect
                v-model:value="row.assigneeEmpNo"
                :options="row.userOptions"
                filterable
                clearable
                placeholder="选择执行人"
                :disabled="!row.wardCode"
              />
            </div>
            <NButton
              size="small"
              tertiary
              type="error"
              style="align-self: center; margin-bottom: 2px"
              @click="emit('removeTarget', row.key)"
            >
              删
            </NButton>
          </div>
        </div>
      </NFormItem>
      <NFormItem label="备注">
        <NInput v-model:value="planForm.remark" type="textarea" :rows="2" maxlength="1000" />
      </NFormItem>
    </NForm>
    <template #footer>
      <NSpace justify="end">
        <NButton @click="show = false">取消</NButton>
        <NButton type="primary" :loading="saving" @click="emit('submit')">创建</NButton>
      </NSpace>
    </template>
  </NModal>
</template>

<style scoped>
.target-block {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.target-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.target-toolbar-spacer {
  flex: 1;
}

.target-row {
  display: flex;
  align-items: flex-end;
  gap: 8px;
}

.target-field {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.target-field-label {
  font-size: 12px;
  color: var(--color-text-muted);
  line-height: 1.2;
}

.req {
  color: var(--color-error);
  margin-right: 2px;
}
</style>
