<script setup lang="ts">
import { computed, type Component } from 'vue'
import { isFlagOn, toFlag } from '@sheet/core'
import type { FieldViewModel } from './useSheetEngine'
import TextField from './fields/TextField.vue'
import MemoField from './fields/MemoField.vue'
import DateField from './fields/DateField.vue'
import DateTimeField from './fields/DateTimeField.vue'
import TimeField from './fields/TimeField.vue'
import BoolField from './fields/BoolField.vue'
import SelectField from './fields/SelectField.vue'
import ComboboxField from './fields/ComboboxField.vue'
import MultiSelectField from './fields/MultiSelectField.vue'
import RadioField from './fields/RadioField.vue'
import CheckboxField from './fields/CheckboxField.vue'
import MediaField from './fields/MediaField.vue'

/**
 * 现行 ControlType → 编辑器（父单与 TableSheet 行共用）。
 * Text / Number → TextField；未知类型回退 Text。
 */
const props = defineProps<{ vm: FieldViewModel }>()
const emit = defineEmits<{
  update: [value: string | null, text?: string | null, additionalText?: string | null]
}>()

const unit = computed(() => props.vm.item.unit || '')
const required = computed(() => isFlagOn(props.vm.ui.required))
const locked = computed(
  () => isFlagOn(props.vm.ui.disabled) || isFlagOn(props.vm.ui.isReadonly),
)
const disabledFlag = computed(() => toFlag(locked.value))
const readonlyFlag = computed(() => toFlag(false))

const editor = computed((): Component => {
  switch (props.vm.item.controlType) {
    case 'Text':
    case 'Number':
      return TextField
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
</script>

<template>
  <div class="field-block">
    <div class="field-label">
      <span v-if="required" class="req">*</span>
      <span>{{ vm.item.caption || vm.code }}</span>
      <span v-if="unit" class="unit">{{ unit }}</span>
    </div>
    <component
      :is="editor"
      :vm="vm"
      :readonly="readonlyFlag"
      :disabled="disabledFlag"
      @update="(v: string | null, t?: string | null, a?: string | null) => emit('update', v, t, a)"
    />
    <div v-if="vm.errors.length" class="field-err">{{ vm.errors[0] }}</div>
  </div>
</template>

<style scoped>
.field-block {
  padding: 12px 14px 14px;
  background: #fff;
}
.field-block + .field-block {
  border-top: 1px solid #eef1f4;
}
.field-label {
  margin-bottom: 8px;
  font-size: 14px;
  font-weight: 600;
  color: #1d2939;
  line-height: 1.35;
}
.req {
  color: #d92d20;
  margin-right: 2px;
}
.unit {
  margin-left: 6px;
  font-weight: 400;
  font-size: 12px;
  color: #667085;
}
.field-err {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.4;
  color: #d92d20;
}
.field-block :deep(.van-cell) {
  padding: 8px 10px;
  background: #f8fafc;
  border-radius: 8px;
}
.field-block :deep(.van-field__control) {
  font-size: 15px;
  color: #1d2939;
}
.field-block :deep(.van-field__control::placeholder) {
  color: #98a2b3;
}
</style>
