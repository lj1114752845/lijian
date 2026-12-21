<script setup lang="ts">
import { computed, ref } from 'vue'
import { Field, Popup, DatePicker, TimePicker } from 'vant'
import type { Flag } from '@sheet/core'
import type { FieldViewModel } from '../useSheetEngine'

const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

const show = ref(false)
const step = ref<'date' | 'time'>('date')
const locked = computed(() => props.disabled === 1 || props.readonly === 1)
const draftDate = ref<string[]>([])
const draftTime = ref<string[]>(['12', '00'])

const display = computed(() => props.vm.data.value ?? '')

function open(): void {
  if (locked.value) return
  const v = props.vm.data.value
  const now = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  if (v && /^\d{4}-\d{2}-\d{2}/.test(v)) {
    draftDate.value = v.slice(0, 10).split('-')
    const m = v.match(/(\d{2}):(\d{2})/)
    draftTime.value = m ? [m[1]!, m[2]!] : [pad(now.getHours()), pad(now.getMinutes())]
  } else {
    draftDate.value = [`${now.getFullYear()}`, pad(now.getMonth() + 1), pad(now.getDate())]
    draftTime.value = [pad(now.getHours()), pad(now.getMinutes())]
  }
  step.value = 'date'
  show.value = true
}

function onDateConfirm({ selectedValues }: { selectedValues: string[] }): void {
  draftDate.value = selectedValues
  step.value = 'time'
}

function onTimeConfirm({ selectedValues }: { selectedValues: string[] }): void {
  draftTime.value = selectedValues
  show.value = false
  const value = `${draftDate.value.join('-')} ${selectedValues[0]}:${selectedValues[1]}`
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
      :model-value="display"
      :disabled="locked"
      :placeholder="String(props.vm.item.placeholder || '选择日期时间')"
      clearable
      @click="open"
      @clear="onClear"
    />
    <Popup v-model:show="show" position="bottom" round>
      <DatePicker
        v-if="step === 'date'"
        title="选择日期"
        :model-value="draftDate"
        @confirm="onDateConfirm"
        @cancel="show = false"
      />
      <TimePicker
        v-else
        title="选择时间"
        :model-value="draftTime"
        :columns-type="['hour', 'minute']"
        @confirm="onTimeConfirm"
        @cancel="step = 'date'"
      />
    </Popup>
  </div>
</template>
