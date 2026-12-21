<script setup lang="ts">
import { computed } from 'vue'
import { NInput } from 'naive-ui'

import type { Flag } from '@sheet/core'

import type { FieldViewModel } from '../../composables/fieldTypes'

const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

const unit = computed(() => {
  const u = props.vm.item.ext.Unit
  return u ? String(u) : ''
})

function onInput(v: string): void {
  const val = v === '' ? null : v
  emit('update', val, val)
}
</script>

<template>
  <n-input
    type="textarea"
    :value="props.vm.data.value ?? ''"
    :placeholder="String(props.vm.item.placeholder ?? '')"
    :readonly="readonly === 1"
    :disabled="disabled === 1"
    :rows="3"
    @update:value="onInput"
  >
    <template v-if="unit" #suffix>
      <span class="unit-suffix">{{ unit }}</span>
    </template>
  </n-input>
</template>

<style scoped>
.unit-suffix {
  color: var(--sheet-text-muted, #666);
  font-size: 13px;
  white-space: nowrap;
  user-select: none;
  align-self: flex-end;
  padding-bottom: 4px;
}
</style>
