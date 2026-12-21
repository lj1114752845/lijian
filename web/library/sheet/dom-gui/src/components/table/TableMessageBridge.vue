<script setup lang="ts">
import { watch } from 'vue'
import { useMessage } from 'naive-ui'

import type { GlobalMessage } from '../../composables/fieldTypes'

/**
 * 表格用消息桥：不依赖 inject（SheetTable 多行无单一 engine context）。
 * 须放在 NMessageProvider 子树内。
 */
const props = defineProps<{ messages: GlobalMessage[] }>()
const emit = defineEmits<{ dismiss: [ts: number] }>()

const message = useMessage()

watch(
  () => props.messages.map((m) => m.ts).join(','),
  () => {
    const pending = [...props.messages]
    for (const m of pending) {
      if (m.type === 'error') message.error(m.message, { duration: 2500 })
      else message.success(m.message, { duration: 2500 })
      emit('dismiss', m.ts)
    }
  },
)
</script>

<template>
  <!-- 无 UI：仅副作用转发 Message -->
</template>
