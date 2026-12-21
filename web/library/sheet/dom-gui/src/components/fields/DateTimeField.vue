<script setup lang="ts">
import { NDatePicker } from 'naive-ui'

import type { Flag } from '@sheet/core'

import type { FieldViewModel } from '../../composables/fieldTypes'

const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

/** ISO 字符串 → 时间戳 */
function toTs(iso: string | null): number | null {
  if (!iso) return null
  const ts = Date.parse(iso)
  return Number.isFinite(ts) ? ts : null
}

function onUpdate(ts: number | null): void {
  if (ts === null) {
    emit('update', null, null)
    return
  }
  const d = new Date(ts)
  const pad = (n: number): string => String(n).padStart(2, '0')
  const iso = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}:00`
  emit('update', iso, iso.replace('T', ' ').slice(0, 16))
}
</script>

<template>
  <n-date-picker
    type="datetime"
    format="yyyy-MM-dd HH:mm"
    :value="toTs(props.vm.data.value)"
    :disabled="disabled === 1"
    :placeholder="String(props.vm.item.placeholder ?? '选择日期时间')"
    style="width: 100%"
    @update:value="onUpdate"
  />
</template>