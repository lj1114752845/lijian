<script setup lang="ts">
import { computed } from 'vue'
import { NCheckbox, NCheckboxGroup, NSpace } from 'naive-ui'

import { composeChoice, parseCodes, type Flag } from '@sheet/core'

import type { FieldViewModel } from '../../composables/fieldTypes'

/** 平铺多选：value 逗号拼接编码 */
const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{
  update: [value: string | null, text?: string | null, additionalText?: string | null]
}>()

const selected = computed(() => parseCodes(props.vm.data.value))

function onUpdate(codes: (string | number)[]): void {
  const list = codes.map(String)
  if (!list.length) {
    emit('update', null, null, null)
    return
  }
  const snap = composeChoice(props.vm.options, list, null)
  emit('update', snap.value, snap.text, null)
}
</script>

<template>
  <n-checkbox-group
    :value="selected"
    :disabled="disabled === 1 || readonly === 1"
    @update:value="onUpdate"
  >
    <n-space>
      <n-checkbox v-for="o in props.vm.options" :key="o.value" :value="o.value">
        {{ o.text }}
      </n-checkbox>
    </n-space>
  </n-checkbox-group>
</template>
