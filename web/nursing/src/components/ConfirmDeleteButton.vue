<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { NButton, NModal, NSpace } from 'naive-ui'

const props = withDefaults(
  defineProps<{
    /** 触发按钮文案 */
    label?: string
    /** 弹窗标题 */
    title?: string
    /** 确认操作说明，如「删除科室 内科」 */
    content: string
    /** 倒计时秒数 */
    seconds?: number
    disabled?: boolean
    size?: 'tiny' | 'small' | 'medium' | 'large'
    quaternary?: boolean
    text?: boolean
    buttonType?: 'default' | 'tertiary' | 'primary' | 'info' | 'success' | 'warning' | 'error'
  }>(),
  {
    label: '删除',
    title: '确认删除',
    seconds: 3,
    disabled: false,
    size: 'small',
    quaternary: false,
    text: true,
    buttonType: 'error',
  },
)

const emit = defineEmits<{
  confirm: []
}>()

const show = ref(false)
const left = ref(0)
let timer: ReturnType<typeof setInterval> | null = null

const canConfirm = computed(() => left.value <= 0)
const confirmText = computed(() =>
  canConfirm.value ? '确认删除' : `请等待 ${left.value} 秒`,
)

function clearTimer() {
  if (timer != null) {
    clearInterval(timer)
    timer = null
  }
}

function open() {
  if (props.disabled) return
  show.value = true
  left.value = props.seconds
  clearTimer()
  timer = setInterval(() => {
    left.value -= 1
    if (left.value <= 0) clearTimer()
  }, 1000)
}

function close() {
  show.value = false
  clearTimer()
}

function onConfirm() {
  if (!canConfirm.value) return
  close()
  emit('confirm')
}

watch(show, (v) => {
  if (!v) clearTimer()
})

onBeforeUnmount(clearTimer)
</script>

<template>
  <NButton
    :size="size"
    :type="buttonType"
    :text="text"
    :quaternary="quaternary"
    :disabled="disabled"
    @click="open"
  >
    {{ label }}
  </NButton>
  <NModal
    v-model:show="show"
    preset="dialog"
    :title="title"
    :show-icon="true"
    type="warning"
    :closable="true"
    :mask-closable="false"
  >
    <p class="countdown-msg">{{ content }}</p>
    <p class="countdown-hint">重要数据删除需等待倒计时结束后再确认。</p>
    <template #action>
      <NSpace>
        <NButton @click="close">取消</NButton>
        <NButton type="error" :disabled="!canConfirm" @click="onConfirm">
          {{ confirmText }}
        </NButton>
      </NSpace>
    </template>
  </NModal>
</template>

<style scoped>
.countdown-msg {
  margin: 0 0 8px;
  line-height: 1.5;
}
.countdown-hint {
  margin: 0;
  font-size: 12px;
  color: var(--color-text-muted);
}
</style>
