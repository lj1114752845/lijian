<script setup lang="ts">
import { Checkbox } from 'vant'
import type { Flag } from '@sheet/core'
import type { FieldViewModel } from '../useSheetEngine'

const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

function onChange(v: boolean): void {
  emit('update', v ? '1' : '0', v ? '是' : '否')
}
</script>

<template>
  <Checkbox
    :model-value="props.vm.data.value === '1'"
    :disabled="disabled === 1 || readonly === 1"
    shape="square"
    @update:model-value="onChange"
  >
    {{ props.vm.data.value === '1' ? '是' : '否' }}
  </Checkbox>
</template>
