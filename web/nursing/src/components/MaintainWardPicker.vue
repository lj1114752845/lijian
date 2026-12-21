<script setup lang="ts">
import { onMounted, watch } from 'vue'
import { NCascader, useMessage } from 'naive-ui'
import { useMaintainWard } from '../composables/useMaintainWard'
import { injectSession, useSession } from '../composables/useSession'

const props = withDefaults(
  defineProps<{
    width?: string | number
    placeholder?: string
    disabled?: boolean
  }>(),
  {
    width: 260,
    placeholder: '选择维护病区',
    disabled: false,
  },
)

const emit = defineEmits<{
  change: [wardCode: string]
}>()

const message = useMessage()
const { wardCode, uiNotice, cascaderOptions, loading, loadWards, setWardByCode } = useMaintainWard()
watch(
  () => uiNotice.notice.value,
  (n) => {
    if (n) message[n.type](n.text)
  },
)

function preferFromTopScope(): string | null {
  try {
    let session
    try {
      session = injectSession().session
    } catch {
      session = useSession().session
    }
    const user = session.value?.user
    const scopes = user?.scopes ?? []
    const id = user?.defaultDeptId
    const hit = id != null ? scopes.find((s) => s.id === id) : null
    if (hit && hit.type.toUpperCase() === 'WARD') return hit.code
    return null
  } catch {
    return null
  }
}

onMounted(() => {
  // 首次无维护选中时，可参考顶栏当前病区；之后与顶栏互不干扰、不回写
  void loadWards(preferFromTopScope())
})

watch(wardCode, (code, prev) => {
  if (code && code !== prev) emit('change', code)
})

function onUpdate(value: string | number | null) {
  if (value == null || value === '') return
  setWardByCode(String(value))
}
</script>

<template>
  <NCascader
    :value="wardCode || null"
    :options="cascaderOptions"
    :placeholder="placeholder"
    :disabled="disabled || loading"
    :loading="loading"
    :show-path="true"
    :filterable="true"
    check-strategy="child"
    expand-trigger="hover"
    :style="{ width: typeof width === 'number' ? `${width}px` : width }"
    @update:value="onUpdate"
  />
</template>
