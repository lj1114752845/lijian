<script setup lang="ts">
import { computed, ref } from 'vue'
import { Field, Popup, DatePicker } from 'vant'
import type { Flag } from '@sheet/core'
import type { FieldViewModel } from '../useSheetEngine'

const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

const show = ref(false)
const locked = computed(() => props.disabled === 1 || props.readonly === 1)

const pickerValue = computed(() => {
  const v = props.vm.data.value
  if (v && /^\d{4}-\d{2}-\d{2}/.test(v)) return v.slice(0, 10).split('-')
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return [`${d.getFullYear()}`, pad(d.getMonth() + 1), pad(d.getDate())]
})

function onConfirm({ selectedValues }: { selectedValues: string[] }): void {
  show.value = false
  const value = selectedValues.join('-')
  emit('update', value, value)
}

function onClear(): void {
  emit('update', null, null)
}
</script>

<template>
  <div>
    <Field
      is-link
      readonly
      :model-value="props.vm.data.value ?? ''"
      :disabled="locked"
      :placeholder="String(props.vm.item.placeholder || '选择日期')"
      clearable
      @click="!locked && (show = true)"
      @clear="onClear"
    />
    <Popup v-model:show="show" position="bottom" round>
      <DatePicker
        title="选择日期"
        :model-value="pickerValue"
        @confirm="onConfirm"
        @cancel="show = false"
      />
    </Popup>
  </div>
</template>
