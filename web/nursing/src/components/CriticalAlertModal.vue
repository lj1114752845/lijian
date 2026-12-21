<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { NButton, NModal, NSpin, useMessage } from 'naive-ui'
import { ApiError } from '../api/http'
import { listCriticalAlerts, signCriticalValue, type CriticalValue } from '../api/criticalValues'
import { onRealtimeEvent, type RealtimeEvent } from '../api/realtime'
import { criticalValueDetailLines, criticalValueTitle } from '../utils/criticalTask'
import { createDebouncedReload } from '../composables/useRealtimeReload'

/**
 * 危急值强制弹窗（全局挂载）：
 * - 只弹给管辖护士（后端 /critical-values/alerts 已按责护过滤；无责护兜底病区全员）；
 * - 无关闭/ESC/遮罩关闭，唯一动作「确认签收」→ /critical-values/{id}/sign；
 * - 弹窗状态以危急值表为准：未签收刷新/换端继续弹；
 * - 跨端同步：他端签收后 TASK_CHANGED SSE 到达 → 当前弹窗消失并提示「已被确认」；
 * - 多条队列逐条签收（后端按报告时间正序）。
 */
const props = defineProps<{
  wardCode: string
  myEmpNo: string
}>()

const message = useMessage()
const queue = ref<CriticalValue[]>([])
const confirming = ref(false)
const loading = ref(false)

/** 弹窗是唯一待签收入口：查询失败必须可见并自动重试，不能静默。 */
const RETRY_MS = 30_000
let retryTimer: ReturnType<typeof setTimeout> | null = null
let failureNotified = false

function scheduleRetry() {
  if (retryTimer != null) return
  retryTimer = setTimeout(() => {
    retryTimer = null
    void load()
  }, RETRY_MS)
}

function cancelRetry() {
  if (retryTimer != null) {
    clearTimeout(retryTimer)
    retryTimer = null
  }
}

const current = computed<CriticalValue | null>(() => queue.value[0] ?? null)
const show = computed(() => current.value != null)
const title = computed(() => (current.value ? criticalValueTitle(current.value) : ''))
const lines = computed(() => (current.value ? criticalValueDetailLines(current.value) : []))
const remaining = computed(() => queue.value.length)

async function load() {
  const ward = (props.wardCode ?? '').trim()
  if (!ward || !props.myEmpNo) {
    cancelRetry()
    queue.value = []
    return
  }
  loading.value = true
  try {
    queue.value = await listCriticalAlerts(ward)
    failureNotified = false
    cancelRetry()
  } catch {
    // 唯一通道失效要能被感知，并自动重试
    if (!failureNotified) {
      failureNotified = true
      message.error('危急值提醒加载失败，正在自动重试')
    }
    scheduleRetry()
  } finally {
    loading.value = false
  }
}

const debounced = createDebouncedReload(load)

/** 按 id 移除；返回被移除的是否是正在展示的那条。 */
function removeTask(taskId: string): boolean {
  const idx = queue.value.findIndex((t) => t.id === taskId)
  if (idx < 0) return false
  const wasCurrent = idx === 0
  queue.value.splice(idx, 1)
  return wasCurrent
}

/** 他端确认/取消 → 本地队列移除该条；正在展示的消失并提示。 */
function dropTask(taskId: string, reason: 'confirmed' | 'cancelled') {
  if (removeTask(taskId)) {
    message.info(reason === 'confirmed' ? '该危急值已被确认' : '该危急值已取消')
  }
}

function onEvent(e: RealtimeEvent) {
  if (e.type !== 'TASK_CHANGED') return
  const op = (e.op ?? '').toUpperCase()
  if (
    op === 'CRITICAL_RAISED' ||
    op === 'CRITICAL_UPDATED' ||
    op === 'CREATE' ||
    op === 'CRITICAL_CANCELLED'
  ) {
    // 新危急值入站/作废：重拉队列（后端已过滤归属与开放态）
    debounced.schedule()
    return
  }
  if ((op === 'COMPLETE' || op === 'CANCEL') && e.taskId) {
    // 他端确认：本端弹窗消失＋提示；本端自己确认的在 onConfirm 里已处理，dropTask 幂等
    dropTask(e.taskId, op === 'COMPLETE' ? 'confirmed' : 'cancelled')
  }
}

async function onConfirm() {
  const row = current.value
  if (!row || confirming.value) return
  confirming.value = true
  try {
    await signCriticalValue(row.id)
    // 按 id 移除：他端 SSE COMPLETE 可能已先移除本条，按位置 shift 会误删队列里的下一条
    removeTask(row.id)
    message.success('已签收')
  } catch (e) {
    if (e instanceof ApiError && e.code === 409) {
      // 并发：该条已被他端签收或被 HIS 作废，reason 不臆断；移除后以后端为准重拉
      removeTask(row.id)
      message.info('该危急值状态已变化')
      debounced.schedule()
    } else {
      message.error(e instanceof Error ? e.message : '签收失败')
    }
  } finally {
    confirming.value = false
  }
}

let off: (() => void) | null = null
onMounted(() => {
  off = onRealtimeEvent(onEvent)
  void load()
})
onUnmounted(() => {
  off?.()
  debounced.dispose()
  cancelRetry()
})
watch(() => props.wardCode, () => void load())
</script>

<template>
  <NModal
    :show="show"
    :mask-closable="false"
    :close-on-esc="false"
    :closable="false"
    transform-origin="center"
  >
    <div class="critical-card">
      <NSpin :show="loading && !current" size="small">
        <template v-if="current">
          <header class="critical-head">
            <span class="critical-badge">危急值</span>
            <span class="critical-title">{{ title }}</span>
            <span v-if="remaining > 1" class="critical-count">还有 {{ remaining - 1 }} 条待确认</span>
          </header>
          <div class="critical-body">
            <div v-for="r in lines" :key="r.label" class="critical-row">
              <span class="critical-label">{{ r.label }}</span>
              <span class="critical-value">{{ r.value }}</span>
            </div>
          </div>
          <footer class="critical-foot">
            <p class="critical-tip">请立即核对并通知医生处理。确认前本弹窗不会关闭。</p>
            <NButton type="error" size="large" block :loading="confirming" @click="onConfirm">
              确认签收
            </NButton>
          </footer>
        </template>
      </NSpin>
    </div>
  </NModal>
</template>

<style scoped>
.critical-card {
  width: 440px;
  max-width: calc(100vw - 32px);
  background: var(--color-surface);
  border-radius: 12px;
  border-top: 4px solid var(--color-error);
  padding: 18px 20px 16px;
  box-shadow: 0 12px 40px rgba(0, 0, 0, 0.25);
}
.critical-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
.critical-badge {
  background: var(--color-error);
  color: var(--color-on-primary);
  font-size: 12px;
  font-weight: 700;
  padding: 2px 8px;
  border-radius: 4px;
  flex-shrink: 0;
}
.critical-title {
  font-size: 15px;
  font-weight: 600;
  line-height: 1.35;
  color: var(--color-text);
}
.critical-count {
  margin-left: auto;
  font-size: 12px;
  color: var(--color-text-muted);
  flex-shrink: 0;
}
.critical-body {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px 12px;
  background: var(--card-action-bg);
  border-radius: 8px;
}
.critical-row {
  display: flex;
  gap: 10px;
  font-size: 14px;
  line-height: 1.4;
}
.critical-label {
  color: var(--color-text-muted);
  flex-shrink: 0;
  width: 52px;
}
.critical-value {
  font-weight: 600;
  color: var(--color-text);
  word-break: break-all;
}
.critical-foot {
  margin-top: 14px;
}
.critical-tip {
  font-size: 12px;
  color: var(--color-text-muted);
  margin: 0 0 10px;
}
</style>
