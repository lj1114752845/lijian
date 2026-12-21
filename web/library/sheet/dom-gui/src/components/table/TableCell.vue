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

/**
 * 表格单元格：无标题、贴满格子。
 * Radio→Select、Checkbox→MultiSelect。
 */
const props = defineProps<{
  vm: FieldViewModel
  /** 表格整表锁或行级禁用 */
  tableLocked: boolean
}>()

const emit = defineEmits<{
  update: [value: string | null, text?: string | null, additionalText?: string | null]
}>()

const hidden = computed(() => !isFlagOn(props.vm.ui.visible))

const locked = computed(
  () =>
    props.tableLocked ||
    isFlagOn(props.vm.ui.disabled) ||
    isFlagOn(props.vm.ui.isReadonly),
)

const disabledFlag = computed(() => toFlag(locked.value))
/** 表格内编辑器一律走 disabled 灰态，不再单独 readonly */
const readonlyFlag = computed(() => toFlag(false))

const editorType = computed((): string => {
  const t = String(props.vm.item.controlType)
  if (t === 'Radio') return 'Select'
  if (t === 'Checkbox') return 'MultiSelect'
  return t
})

const editor = computed((): Component => {
  switch (editorType.value) {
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
  <div v-if="hidden" class="cell-hidden" />
  <div v-else class="cell-editor" :class="{ 'cell-error': vm.errors.length }">
    <component
      :is="editor"
      :vm="vm"
      :readonly="readonlyFlag"
      :disabled="disabledFlag"
      @update="onUpdate"
    />
    <NTag
      v-if="vm.errors.length"
      type="error"
      size="tiny"
      :bordered="false"
      class="cell-err-tag"
    >
      !
    </NTag>
  </div>
</template>

<style scoped>
.cell-hidden {
  min-height: 28px;
}

.cell-editor {
  position: relative;
  min-width: 72px;
  width: 100%;
}

.cell-editor :deep(.n-input),
.cell-editor :deep(.n-base-selection),
.cell-editor :deep(.n-date-picker),
.cell-editor :deep(.n-time-picker) {
  width: 100%;
}

.cell-error :deep(.n-input),
.cell-error :deep(.n-base-selection) {
  --n-border: 1px solid var(--sheet-danger, #d03050);
}

.cell-err-tag {
  position: absolute;
  top: 2px;
  right: 2px;
  pointer-events: none;
  z-index: 1;
}
</style>
