<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { NBadge, NButton, NIcon, NPopover, NScrollbar, NSpin, useMessage } from 'naive-ui'
import { NotificationsOutline } from '@vicons/ionicons5'
import {
  ackNotice,
  listMyNotices,
  markAllNoticesRead,
  markNoticeRead,
  type AppNotice,
} from '../api/notices'
import { ApiError } from '../api/http'
import { onRealtimeEvent, realtimeNoticeForMe, type RealtimeEvent } from '../api/realtime'
import { injectSession } from '../composables/useSession'
import NurseLoading from '../components/NurseLoading.vue'
import { useWorkingWard } from '../composables/useWorkingWard'

const message = useMessage()
const router = useRouter()
const { session } = injectSession()

const show = ref(false)
const loading = ref(false)
const marking = ref(false)
const unreadCount = ref(0)
const items = ref<AppNotice[]>([])
/** 首页之后是否还有更早的通知；滚到底自动续拉 */
const hasMore = ref(false)
const loadingMore = ref(false)

const empNo = computed(() => session.value?.user?.empNo?.trim() || '')
const { wardCode } = useWorkingWard()
/** 角标：未读数；>99 由 NBadge max 显示为 99+ */
const badgeValue = computed(() => unreadCount.value)

const NOTICE_DEBOUNCE_MS = 250
let loadSeq = 0
let inFlight = false
let pendingReload = false
let debounceTimer: ReturnType<typeof setTimeout> | null = null

async function loadNow() {
  const seq = ++loadSeq
  if (!empNo.value) {
    if (seq === loadSeq) {
      unreadCount.value = 0
      items.value = []
      hasMore.value = false
    }
    return
  }
  loading.value = true
  try {
    const data = await listMyNotices(wardCode.value)
    if (seq !== loadSeq) return
    unreadCount.value = data.unreadCount
    items.value = data.items || []
    hasMore.value = data.hasMore === true
  } catch (e) {
    if (seq !== loadSeq) return
    if (show.value) {
      message.error(e instanceof Error ? e.message : '加载通知失败')
    }
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

async function runLoad() {
  if (inFlight) {
    pendingReload = true
    return
  }
  inFlight = true
  try {
    await loadNow()
  } finally {
    inFlight = false
    if (pendingReload) {
      pendingReload = false
      scheduleLoad()
    }
  }
}

function scheduleLoad() {
  if (debounceTimer != null) clearTimeout(debounceTimer)
  debounceTimer = setTimeout(() => {
    debounceTimer = null
    void runLoad()
  }, NOTICE_DEBOUNCE_MS)
}

function load() {
  scheduleLoad()
}

/** 滚到底续拉更早一页：游标 = 当前列表最后一条 id；按 id 去重追加，不覆盖首页刷新结果。 */
async function loadMore() {
  if (loadingMore.value || !hasMore.value || !empNo.value) return
  const last = items.value[items.value.length - 1]
  if (!last) return
  loadingMore.value = true
  try {
    const data = await listMyNotices(wardCode.value, { beforeId: last.id })
    const seen = new Set(items.value.map((it) => it.id))
    for (const it of data.items || []) {
      if (!seen.has(it.id)) items.value.push(it)
    }
    hasMore.value = data.hasMore === true
    unreadCount.value = data.unreadCount
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载更多失败')
  } finally {
    loadingMore.value = false
  }
}

const SCROLL_BOTTOM_GAP = 24

function onListScroll(e: Event) {
  const el = e.target as HTMLElement | null
  if (!el) return
  if (el.scrollTop + el.clientHeight >= el.scrollHeight - SCROLL_BOTTOM_GAP) void loadMore()
}

watch(empNo, () => void load(), { immediate: true })

const stopRt = onRealtimeEvent((e: RealtimeEvent) => {
  if (e.type !== 'NOTICE_CHANGED') return
  if (!realtimeNoticeForMe(e, empNo.value, wardCode.value)) return
  void load()
})
onUnmounted(() => {
  if (debounceTimer != null) clearTimeout(debounceTimer)
  debounceTimer = null
  stopRt()
})

watch(show, (open) => {
  if (open) void load()
})

async function onClickItem(row: AppNotice) {
  const important = String(row.level || '').toUpperCase() === 'IMPORTANT'
  // 重要消息：点列表项等同「确认」，避免只标已读却仍在弹窗队列里
  if (important && !row.ackAt) {
    try {
      const r = await ackNotice(row.id, wardCode.value)
      row.ackAt = r.ackAt
      if (!row.read) {
        row.read = true
        unreadCount.value = Math.max(0, unreadCount.value - 1)
      }
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : '确认失败')
      return
    }
  } else if (!row.read) {
    try {
      await markNoticeRead(row.id, wardCode.value)
      row.read = true
      unreadCount.value = Math.max(0, unreadCount.value - 1)
    } catch (e) {
      message.error(e instanceof ApiError ? e.message : '标记已读失败')
      return
    }
  }
  show.value = false
  if (row.bizType === 'QC_CHECK_START') {
    await router.push({ path: '/qc-tasks' })
  }
}

async function onReadAll() {
  if (unreadCount.value < 1) return
  marking.value = true
  try {
    await markAllNoticesRead(wardCode.value)
    unreadCount.value = 0
    for (const it of items.value) it.read = true
    message.success('已全部标为已读')
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '操作失败')
  } finally {
    marking.value = false
  }
}

defineExpose({ reload: load })
</script>

<template>
  <NPopover
    v-model:show="show"
    trigger="click"
    placement="bottom-end"
    :show-arrow="false"
    style="padding: 0"
  >
    <template #trigger>
      <button type="button" class="notice-bell" title="院内通知" aria-label="院内通知">
        <NBadge
          :value="badgeValue"
          :max="99"
          :show="unreadCount > 0"
          :offset="[4, -2]"
        >
          <span class="notice-bell-icon">
            <NIcon :size="20" :component="NotificationsOutline" />
          </span>
        </NBadge>
      </button>
    </template>
    <div class="notice-panel">
      <div class="notice-head">
        <span class="notice-title">院内通知</span>
        <NButton
          text
          size="tiny"
          type="primary"
          :disabled="unreadCount < 1"
          :loading="marking"
          @click="onReadAll"
        >
          全部已读
        </NButton>
      </div>
      <NSpin :show="loading" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
        <div v-if="items.length === 0" class="notice-empty">暂无通知</div>
        <NScrollbar v-else style="max-height: 360px" @scroll="onListScroll">
          <ul class="notice-list">
            <li
              v-for="row in items"
              :key="row.id"
              class="notice-item"
              :class="{ unread: !row.read }"
              @click="onClickItem(row)"
            >
              <div class="notice-item-title">
                <span v-if="String(row.level || '').toUpperCase() === 'IMPORTANT'" class="notice-important">重要</span>{{ row.title }}
              </div>
              <div v-if="row.content" class="notice-item-body">{{ row.content }}</div>
              <div class="notice-item-meta">
                <span v-if="row.planNo">{{ row.planNo }}</span>
                <span v-if="row.createTime">{{ row.createTime }}</span>
              </div>
            </li>
          </ul>
          <div v-if="loadingMore || !hasMore" class="notice-more">
            {{ loadingMore ? '加载中…' : '已经到底了' }}
          </div>
        </NScrollbar>
      </NSpin>
    </div>
  </NPopover>
</template>

<style scoped>
.notice-bell {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  padding: 0;
  border: none;
  border-radius: 10px;
  background: transparent;
  color: var(--color-text);
  cursor: pointer;
  overflow: visible;
}

.notice-bell:hover {
  background: rgba(var(--color-primary-rgb), 0.12);
  color: var(--color-primary);
}

.notice-bell-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
}

.notice-panel {
  width: 340px;
  max-height: 420px;
  display: flex;
  flex-direction: column;
}

.notice-head {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 12px;
  border-bottom: 1px solid var(--color-border);
}

.notice-title {
  font-size: 13px;
  font-weight: 700;
}

.notice-empty {
  padding: 28px 12px;
  text-align: center;
  font-size: 13px;
  color: var(--color-text-muted);
}

.notice-list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.notice-item {
  padding: 10px 12px;
  border-bottom: 1px solid var(--color-border);
  cursor: pointer;
}

.notice-item:hover {
  background: rgba(var(--color-primary-rgb), 0.08);
}

.notice-item.unread {
  background: var(--mix-color-primary-10-color-surface);
}

.notice-item.unread .notice-item-title {
  font-weight: 750;
}

.notice-important {
  display: inline-block;
  margin-right: 4px;
  padding: 0 4px;
  border-radius: 3px;
  background: var(--mix-color-error-12-color-surface);
  color: var(--color-error);
  font-size: 12px;
  line-height: 15px;
  vertical-align: 1px;
}

.notice-item-title {
  font-size: 13px;
  line-height: 1.35;
  color: var(--color-text);
}

.notice-item-body {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.45;
  color: var(--color-text-muted);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.notice-item-meta {
  margin-top: 6px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 12px;
  color: var(--color-text-muted);
}

.notice-more {
  padding: 8px 12px;
  text-align: center;
  font-size: 12px;
  color: var(--color-text-muted);
}
</style>
