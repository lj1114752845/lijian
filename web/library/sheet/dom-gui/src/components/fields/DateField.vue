<script setup lang="ts">
import { NDatePicker } from 'naive-ui'

import type { Flag } from '@sheet/core'

import type { FieldViewModel } from '../../composables/fieldTypes'

const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

function toTs(iso: string | null): number | null {
  if (!iso) return null
  // 仅日期时补正午，避免时区偏移改日
  const normalized = /^\d{4}-\d{2}-\d{2}$/.test(iso) ? `${iso}T12:00:00` : iso
  const ts = Date.parse(normalized)
  return Number.isFinite(ts) ? ts : null
}

function onUpdate(ts: number | null): void {
  if (ts === null) {
    emit('update', null, null)
    return
  }
  const d = new Date(ts)
  const pad = (n: number): string => String(n).padStart(2, '0')
  const value = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
  emit('update', value, value)
}
</script>

<template>
  <n-date-picker
    type="date"
    :value="toTs(props.vm.data.value)"
    :disabled="disabled === 1"
    :placeholder="String(props.vm.item.placeholder ?? '选择日期')"
    style="width: 100%"
    @update:value="onUpdate"
  />
</template>
