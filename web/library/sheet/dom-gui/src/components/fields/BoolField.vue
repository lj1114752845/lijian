<script setup lang="ts">
import { NCheckbox } from 'naive-ui'

import type { Flag } from '@sheet/core'

import type { FieldViewModel } from '../../composables/fieldTypes'

/** 布尔勾选：value '1'/'0'，text 是/否 */
const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

function onChange(v: boolean): void {
  emit('update', v ? '1' : '0', v ? '是' : '否')
}
</script>

<template>
  <n-checkbox
    :checked="props.vm.data.value === '1'"
    :disabled="disabled === 1 || readonly === 1"
    @update:checked="onChange"
  >
    {{ props.vm.data.value === '1' ? '是' : '否' }}
  </n-checkbox>
</template>
