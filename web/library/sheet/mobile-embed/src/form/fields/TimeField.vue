<script setup lang="ts">
import { computed, ref } from 'vue'
import { Field, Popup, TimePicker } from 'vant'
import type { Flag } from '@sheet/core'
import type { FieldViewModel } from '../useSheetEngine'

const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

const show = ref(false)
const locked = computed(() => props.disabled === 1 || props.readonly === 1)

const pickerValue = computed(() => {
  const v = (props.vm.data.value ?? '').trim()
  const m = v.match(/^(\d{1,2}):(\d{2})/)
  if (m) return [m[1]!.padStart(2, '0'), m[2]!]
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return [pad(d.getHours()), pad(d.getMinutes())]
})

function onConfirm({ selectedValues }: { selectedValues: string[] }): void {
  show.value = false
  const value = `${selectedValues[0]}:${selectedValues[1]}`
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
      :placeholder="String(props.vm.item.placeholder || '选择时间')"
      clearable
      @click="!locked && (show = true)"
      @clear="onClear"
    />
    <Popup v-model:show="show" position="bottom" round>
      <TimePicker
        title="选择时间"
        :model-value="pickerValue"
        :columns-type="['hour', 'minute']"
        @confirm="onConfirm"
        @cancel="show = false"
      />
    </Popup>
  </div>
</template>
