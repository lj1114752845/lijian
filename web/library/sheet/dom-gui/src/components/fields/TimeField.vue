<script setup lang="ts">
import { NTimePicker } from 'naive-ui'

import type { Flag } from '@sheet/core'

import type { FieldViewModel } from '../../composables/fieldTypes'

const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

/** "HH:mm" / "HH:mm:ss" → 当日时间戳 */
function toTs(v: string | null): number | null {
  if (!v) return null
  const m = v.trim().match(/^(\d{1,2}):(\d{2})(?::(\d{2}))?$/)
  if (!m) return null
  const d = new Date()
  d.setHours(Number(m[1]), Number(m[2]), Number(m[3] ?? 0), 0)
  return d.getTime()
}

function onUpdate(ts: number | null): void {
  if (ts === null) {
    emit('update', null, null)
    return
  }
  const d = new Date(ts)
  const pad = (n: number): string => String(n).padStart(2, '0')
  const value = `${pad(d.getHours())}:${pad(d.getMinutes())}`
  emit('update', value, value)
}
</script>

<template>
  <n-time-picker
    format="HH:mm"
    :value="toTs(props.vm.data.value)"
    :disabled="disabled === 1"
    :placeholder="String(props.vm.item.placeholder ?? '选择时间')"
    style="width: 100%"
    @update:value="onUpdate"
  />
</template>