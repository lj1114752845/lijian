<script setup lang="ts">
import { computed } from 'vue'
import { NSelect } from 'naive-ui'

import type { Flag } from '@sheet/core'

import type { FieldViewModel } from '../../composables/fieldTypes'

/** 下拉单选：只写 value + text，不做「其他」补充备注 */
const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{
  update: [value: string | null, text?: string | null, additionalText?: string | null]
}>()

const options = computed(() =>
  props.vm.options.map((o) => ({ label: o.text, value: o.value })),
)

function onSelect(v: string | null): void {
  if (v === null) {
    emit('update', null, null, null)
    return
  }
  const opt = props.vm.options.find((o) => o.value === v)
  const text = opt?.text ?? v
  emit('update', v, text, null)
}
</script>

<template>
  <n-select
    :value="props.vm.data.value"
    :options="options"
    :disabled="disabled === 1 || readonly === 1"
    filterable
    clearable
    :placeholder="String(props.vm.item.placeholder ?? '请选择')"
    style="width: 100%"
    @update:value="onSelect"
  />
</template>
