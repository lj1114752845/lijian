<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { NButton, NModal, useMessage } from 'naive-ui'
import { ApiError } from '../api/http'
import {
  ackScreenNotice,
  listPendingScreenNotices,
  type ScreenNotice,
} from '../api/notices'
import { connectScreenRealtime, type ScreenRealtimeEvent } from '../api/realtime'

/**
 * 大屏重要通知弹窗（全局挂载）。
 * - 只展示 IMPORTANT 且 screenEnabled=true 的待确认通知；
 * - 结构与护理端 NoticeAckModal 一致，确认后幂等出队；
 * - 订阅 DASH SSE NOTICE_CHANGED，创建/撤回/确认后重拉待确认队列；
 * - 首次挂载与页面重新可见时补拉一次，防止休眠期间漏事件。
 */
const props = defineProps<{
  wardCode: string
}>()

const message = useMessage()
const queue = ref<ScreenNotice[]>([])
const acking = ref(false)

const current = computed<ScreenNotice | null>(() => queue.value[0] ?? null)
const show = computed(() => current.value != null)

let stopSse: (() => void) | null = null
let loadSeq = 0
let mounted = true

async function load() {
  const ward = (props.wardCode ?? '').trim()
  if (!ward) {
    queue.value = []
    return
  }
  if (acking.value) return
  const seq = ++loadSeq
  try {
    const rows = await listPendingScreenNotices(ward)
    if (!mounted || seq !== loadSeq) return
    queue.value = rows.filter(
      (r) => String(r.level ?? '').toUpperCase() === 'IMPORTANT' && r.screenEnabled === true,
    )
  } catch {
    // 大屏常驻：失败静默，SSE 重连/下次可见时补拉
  }
}

async function onAck() {
  const row = current.value
  if (!row || acking.value) return
  acking.value = true
  try {
    await ackScreenNotice(row.id, props.wardCode)
    queue.value = queue.value.filter((x) => x.id !== row.id)
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '确认失败，请重试')
  } finally {
    acking.value = false
  }
  void load()
}

function onRealtimeEvent(e: ScreenRealtimeEvent) {
  if (e.type !== 'NOTICE_CHANGED') return
  const op = (e.op ?? 'CREATE').trim().toUpperCase()
  if (op === 'CREATE') {
    // 只有「重要 + 勾选大屏」才需要拉队列；WARD 事件顺手排除其它病区
    if (String(e.level ?? '').toUpperCase() !== 'IMPORTANT') return
    if (e.screenEnabled !== true) return
    const scope = (e.scope ?? '').trim().toUpperCase()
    if (scope === 'WARD') {
      const target = (e.wardCode ?? '').trim().toUpperCase()
      const mine = (props.wardCode ?? '').trim().toUpperCase()
      if (!mine || target !== mine) return
    }
  }
  // CREATE 入队；WITHDRAW / ACK 让当前弹窗尽快消失
  void load()
}

function connect() {
  stopSse?.()
  stopSse = connectScreenRealtime({
    wardCode: props.wardCode,
    onEvent: onRealtimeEvent,
    // 断线重连/首次连上后补拉一次，覆盖断线期间的事件
    onOpen: () => void load(),
  })
}

function onVisibilityChange() {
  if (!document.hidden) void load()
}

onMounted(() => {
  void load()
  connect()
  document.addEventListener('visibilitychange', onVisibilityChange)
})

watch(
  () => props.wardCode,
  () => {
    queue.value = []
    void load()
    connect()
  },
)

onUnmounted(() => {
  mounted = false
  loadSeq += 1
  stopSse?.()
  stopSse = null
  document.removeEventListener('visibilitychange', onVisibilityChange)
})
</script>

<template>
  <NModal
    :show="show"
    :mask-closable="false"
    :close-on-esc="false"
    :closable="false"
    transform-origin="center"
  >
    <div class="screen-notice" role="alertdialog" aria-modal="true">
      <div class="screen-notice__head">
        <span class="screen-notice__badge">重要通知</span>
        <span v-if="queue.length > 1" class="screen-notice__count">
          待确认 {{ queue.length }}
        </span>
      </div>
      <h3 class="screen-notice__title">{{ current?.title }}</h3>
      <p v-if="current?.content" class="screen-notice__content">{{ current.content }}</p>
      <div class="screen-notice__meta">
        <span>{{ current?.createName || current?.createBy || '—' }}</span>
        <span>{{ current?.createTime || '' }}</span>
      </div>
      <div class="screen-notice__foot">
        <NButton type="primary" size="large" :loading="acking" @click="onAck">
          我知道了
        </NButton>
      </div>
    </div>
  </NModal>
</template>

<style scoped>
.screen-notice {
  width: min(92vw, 560px);
  padding: 24px 28px 20px;
  border-radius: 14px;
  background: var(--panel-bg);
  color: var(--text-h);
  box-shadow: 0 20px 60px rgb(0 0 0 / 28%);
}

.screen-notice__head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.screen-notice__badge {
  padding: 3px 10px;
  border-radius: 4px;
  background: rgba(var(--color-error-rgb), 0.12);
  color: var(--color-error);
  font-size: 13px;
  font-weight: 600;
}

.screen-notice__count {
  color: var(--text-muted);
  font-size: 13px;
}

.screen-notice__title {
  margin: 14px 0 8px;
  font-size: 22px;
  font-weight: 600;
  line-height: 1.45;
}

.screen-notice__content {
  margin: 0 0 14px;
  color: var(--text);
  font-size: 16px;
  line-height: 1.75;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 50vh;
  overflow: auto;
}

.screen-notice__meta {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  color: var(--text-muted);
  font-size: 13px;
}

.screen-notice__foot {
  display: flex;
  justify-content: flex-end;
  margin-top: 18px;
}
</style>
