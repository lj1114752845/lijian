<script setup lang="ts">
import { computed } from 'vue'
import { Field } from 'vant'
import { isNumberControlType, isPartialNumberInput, type Flag } from '@sheet/core'
import type { FieldViewModel } from '../useSheetEngine'

const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

const numeric = computed(() => isNumberControlType(props.vm.item.controlType))

function onChange(v: string): void {
  if (numeric.value && !isPartialNumberInput(v)) return
  const t = v.trim() === '' ? null : v
  emit('update', t, t)
}
</script>

<template>
  <Field
    :model-value="props.vm.data.value ?? ''"
    :readonly="readonly === 1"
    :disabled="disabled === 1"
    :placeholder="String(props.vm.item.placeholder || (numeric ? '请输入数字' : '请输入'))"
    :type="numeric ? 'number' : 'text'"
    clearable
    @update:model-value="onChange"
  />
</template>
