<script setup lang="ts">
import { onMounted, watch } from 'vue'
import { NCascader } from 'naive-ui'
import { useWorkingWard } from '../composables/useWorkingWard'

const props = withDefaults(
  defineProps<{
    width?: string | number
    placeholder?: string
    disabled?: boolean
  }>(),
  {
    width: 260,
    placeholder: '选择病区',
    disabled: false,
  },
)

const emit = defineEmits<{
  change: [wardCode: string]
}>()

const {
  wardCode,
  cascaderOptions,
  loading,
  switching,
  wardLocked,
  topIsDept,
  loadWards,
  setWardByCode,
} = useWorkingWard()

onMounted(() => {
  void loadWards()
})

watch(wardCode, (code, prev) => {
  if (code && code !== prev) emit('change', code)
})

async function onUpdate(value: string | number | Array<string | number> | null) {
  if (value == null || value === '') return
  const leaf = Array.isArray(value) ? value[value.length - 1] : value
  if (leaf == null || leaf === '') return
  setWardByCode(leaf)
}
</script>

<template>
  <NCascader
    :value="wardCode || null"
    :options="cascaderOptions"
    :placeholder="topIsDept ? '本科室下病区' : placeholder"
    :disabled="disabled || switching || wardLocked"
    :loading="loading"
    :show-path="true"
    :filterable="true"
    check-strategy="child"
    expand-trigger="hover"
    :style="{ width: typeof width === 'number' ? `${width}px` : width }"
    @update:value="onUpdate"
  />
</template>
