<script setup lang="ts">
import { computed, type Component } from 'vue'
import { NTag } from 'naive-ui'

import { isFlagOn, toFlag } from '@sheet/core'

import type { FieldViewModel } from '../../composables/fieldTypes'
import TextField from '../fields/TextField.vue'
import MemoField from '../fields/MemoField.vue'
import DateField from '../fields/DateField.vue'
import DateTimeField from '../fields/DateTimeField.vue'
import TimeField from '../fields/TimeField.vue'
import BoolField from '../fields/BoolField.vue'
import SelectField from '../fields/SelectField.vue'
import ComboboxField from '../fields/ComboboxField.vue'
import MultiSelectField from '../fields/MultiSelectField.vue'
import RadioField from '../fields/RadioField.vue'
import CheckboxField from '../fields/CheckboxField.vue'
import MediaField from '../fields/MediaField.vue'

/** 单表字段行：标题 + 编辑器（表单布局，非表格单元格） */
const props = defineProps<{
  vm: FieldViewModel
  formLocked: boolean
}>()

const emit = defineEmits<{
  update: [value: string | null, text?: string | null, additionalText?: string | null]
}>()

const hidden = computed(() => !isFlagOn(props.vm.ui.visible))

const locked = computed(
  () =>
    props.formLocked ||
    isFlagOn(props.vm.ui.disabled) ||
    isFlagOn(props.vm.ui.isReadonly),
)

const disabledFlag = computed(() => toFlag(locked.value))
const readonlyFlag = computed(() => toFlag(false))

const requiredMark = computed(() => isFlagOn(props.vm.ui.required))

const editor = computed((): Component => {
  switch (String(props.vm.item.controlType)) {
    case 'Memo':
      return MemoField
    case 'Date':
      return DateField
    case 'DateTime':
      return DateTimeField
    case 'Time':
      return TimeField
    case 'Bool':
      return BoolField
    case 'Select':
      return SelectField
    case 'Combobox':
      return ComboboxField
    case 'MultiSelect':
      return MultiSelectField
    case 'Radio':
      return RadioField
    case 'Checkbox':
      return CheckboxField
    case 'Image':
    case 'Video':
    case 'File':
      return MediaField
    default:
      return TextField
  }
})

function onUpdate(
  value: string | null,
  text?: string | null,
  additionalText?: string | null,
): void {
  if (locked.value) return
  emit('update', value, text, additionalText)
}
</script>

<template>
  <div v-if="!hidden" class="form-field" :class="{ 'form-field-error': vm.errors.length }">
    <div class="form-label">
      <span v-if="requiredMark" class="req">*</span>
      <span>{{ vm.item.caption }}</span>
    </div>
    <div class="form-control">
      <component
        :is="editor"
        :vm="vm"
        :readonly="readonlyFlag"
        :disabled="disabledFlag"
        @update="onUpdate"
      />
      <div v-if="vm.errors.length" class="form-errors">
        <NTag
          v-for="(err, i) in vm.errors"
          :key="i"
          type="error"
          size="small"
          :bordered="false"
        >
          {{ err }}
        </NTag>
      </div>
    </div>
  </div>
</template>

<style scoped>
.form-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-bottom: 14px;
}

.form-label {
  font-size: 13px;
  color: var(--sheet-text, #333);
  font-weight: 500;
}

.req {
  color: var(--sheet-danger, #d03050);
  margin-right: 2px;
}

.form-control {
  width: 100%;
  min-width: 0;
}

.form-control :deep(.n-input),
.form-control :deep(.n-base-selection),
.form-control :deep(.n-date-picker),
.form-control :deep(.n-time-picker) {
  width: 100%;
}

.form-errors {
  margin-top: 4px;
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.form-field-error :deep(.n-input),
.form-field-error :deep(.n-base-selection) {
  --n-border: 1px solid var(--sheet-danger, #d03050);
}
</style>
