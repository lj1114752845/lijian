<script setup lang="ts">
import { NRadio, NRadioGroup, NSpace } from 'naive-ui'

import type { Flag } from '@sheet/core'

import type { FieldViewModel } from '../../composables/fieldTypes'

/** 平铺单选 */
const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{
  update: [value: string | null, text?: string | null, additionalText?: string | null]
}>()

function onUpdate(v: string | null): void {
  if (v === null || v === '') {
    emit('update', null, null, null)
    return
  }
  const opt = props.vm.options.find((o) => o.value === v)
  emit('update', v, opt?.text ?? v, null)
}
</script>

<template>
  <n-radio-group
    :value="props.vm.data.value"
    :disabled="disabled === 1 || readonly === 1"
    @update:value="onUpdate"
  >
    <n-space>
      <n-radio v-for="o in props.vm.options" :key="o.value" :value="o.value">
        {{ o.text }}
      </n-radio>
    </n-space>
  </n-radio-group>
</template>
