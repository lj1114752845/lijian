<script setup lang="ts">
import { Field } from 'vant'
import type { Flag } from '@sheet/core'
import type { FieldViewModel } from '../useSheetEngine'

const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

function onChange(v: string): void {
  const t = v.trim() === '' ? null : v
  emit('update', t, t)
}
</script>

<template>
  <Field
    type="textarea"
    rows="3"
    autosize
    :model-value="props.vm.data.value ?? ''"
    :readonly="readonly === 1"
    :disabled="disabled === 1"
    :placeholder="String(props.vm.item.placeholder || '请输入')"
    @update:model-value="onChange"
  />
</template>
