<script setup lang="ts">
import { computed } from 'vue'
import { NSelect } from 'naive-ui'

import type { Flag } from '@sheet/core'
import { composeChoice, parseCodes } from '@sheet/core'

import type { FieldViewModel } from '../../composables/fieldTypes'

/** 下拉多选：仅逗号拼接 value/text，不做「其他」补充备注 */
const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{
  update: [value: string | null, text?: string | null, additionalText?: string | null]
}>()

const options = computed(() =>
  props.vm.options.map((o) => ({ label: o.text, value: o.value })),
)

const valueArray = computed(() => parseCodes(props.vm.data.value))

function onSelect(v: Array<string | number> | null): void {
  const codes = (v ?? []).map(String)
  if (codes.length === 0) {
    emit('update', null, null, null)
    return
  }
  const snap = composeChoice(props.vm.options, codes, null)
  emit('update', snap.value, snap.text, snap.additionalText)
}
</script>

<template>
  <n-select
    :value="valueArray"
    :options="options"
    :disabled="disabled === 1 || readonly === 1"
    multiple
    filterable
    clearable
    max-tag-count="responsive"
    :placeholder="String(props.vm.item.placeholder ?? '请选择')"
    style="width: 100%"
    @update:value="onSelect"
  />
</template>
