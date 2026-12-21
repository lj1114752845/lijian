<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { NButton, NModal, NSpin, useMessage } from 'naive-ui'
import { ApiError } from '../api/http'
import { ackNotice, listPendingAck, type AppNotice } from '../api/notices'
import { onRealtimeEvent, type RealtimeEvent } from '../api/realtime'

/**
 * 重要通知强制弹窗（全局挂载）。
 * - 只弹「重要且未确认」的通知；不可关闭/ESC/遮罩关闭，唯一动作「我知道了」→ /ack；
 * - 以服务端为准：刷新/换端/重登继续弹，确认后消失（幂等，无需处理并发冲突）；
 * - 撤回或他端确认：SSE NOTICE_CHANGED 到达后重拉队列。
 */
const props = defineProps<{
  wardCode: string
}>()

const message = useMessage()
const queue = ref<AppNotice[]>([])
const loading = ref(false)
const acking = ref(false)

const current = computed<AppNotice | null>(() => queue.value[0] ?? null)
const show = computed(() => current.value != null)

let reloadTimer: ReturnType<typeof setTimeout> | null = null

async function load() {
  const ward = (props.wardCode ?? '').trim()
  if (!ward) {
    queue.value = []
    return
  }
  loading.value = true
  try {
    queue.value = await listPendingAck(ward)
  } catch {
    // 静默：下次 SSE / 定时重试会补
  } finally {
    loading.value = false
  }
}

function scheduleReload() {
  if (reloadTimer != null) return
  reloadTimer = setTimeout(() => {
    reloadTimer = null
    void load()
  }, 300)
}

async function onAck() {
  const row = current.value
  if (!row || acking.value) return
  acking.value = true
  try {
    await ackNotice(row.id, props.wardCode)
    queue.value = queue.value.filter((x) => x.id !== row.id)
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '确认失败，请重试')
    void load()
  } finally {
    acking.value = false
  }
}

const stopRt = onRealtimeEvent((e: RealtimeEvent) => {
  if (e.type === 'NOTICE_CHANGED') scheduleReload()
})

onMounted(() => {
  void load()
})

watch(
  () => props.wardCode,
  () => {
    void load()
  },
)

onUnmounted(() => {
  stopRt()
  if (reloadTimer != null) clearTimeout(reloadTimer)
})

defineExpose({ reload: load })
</script>

<template>
  <NModal
    :show="show"
    :mask-closable="false"
    :close-on-esc="false"
    :closable="false"
    transform-origin="center"
  >
    <div class="notice-ack">
      <div class="notice-ack__head">
        <span class="notice-ack__badge">重要通知</span>
        <span v-if="queue.length > 1" class="notice-ack__count">待确认 {{ queue.length }}</span>
      </div>
      <h3 class="notice-ack__title">{{ current?.title }}</h3>
      <p v-if="current?.content" class="notice-ack__content">{{ current.content }}</p>
      <div class="notice-ack__meta">
        <span>{{ current?.createName || current?.createBy || '—' }}</span>
        <span>{{ current?.createTime || '' }}</span>
      </div>
      <div class="notice-ack__foot">
        <NSpin v-if="loading && !current" size="small" />
        <NButton type="primary" :loading="acking" @click="onAck">我知道了</NButton>
      </div>
    </div>
  </NModal>
</template>

<style scoped>
.notice-ack {
  width: min(92vw, 460px);
  padding: 20px 22px 16px;
  border-radius: 12px;
  background: var(--color-surface);
  box-shadow: 0 16px 48px rgb(0 0 0 / 22%);
}
.notice-ack__head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.notice-ack__badge {
  padding: 2px 8px;
  border-radius: 4px;
  background: var(--mix-color-error-12-color-surface);
  color: var(--color-error);
  font-size: 12px;
  font-weight: 600;
}
.notice-ack__count {
  color: var(--color-text-muted);
  font-size: 12px;
}
.notice-ack__title {
  margin: 10px 0 6px;
  font-size: 17px;
  font-weight: 600;
  line-height: 1.5;
}
.notice-ack__content {
  margin: 0 0 10px;
  color: var(--color-text);
  font-size: 14px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 45vh;
  overflow: auto;
}
.notice-ack__meta {
  display: flex;
  justify-content: space-between;
  color: var(--color-text-muted);
  font-size: 12px;
}
.notice-ack__foot {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
</style>
