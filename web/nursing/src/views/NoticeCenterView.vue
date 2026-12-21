<script setup lang="ts">
import { h, onMounted, ref } from 'vue'
import { NButton, NDataTable, NModal, NScrollbar, NSpace, NSpin, NTag, useMessage } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import {
  listMyNotices,
  listSentNotices,
  noticeStats,
  withdrawNotice,
  type AppNotice,
  type NoticeStats,
} from '../api/notices'
import { ApiError } from '../api/http'
import { useWorkingWard } from '../composables/useWorkingWard'
import NoticeCenterSendForm from './NoticeCenterSendForm.vue'

/**
 * 通知管理（独立模块）：发通知（NoticeCenterSendForm）/ 我发出的（含回执、撤回）/ 我收到的。
 * 发送范围由后端强校验；前端只提供入口与「发送前预览人数」。
 */
const message = useMessage()
const { wardCode, loadWards } = useWorkingWard()

const tab = ref<'send' | 'sent' | 'inbox'>('send')
const tabs = [
  { key: 'send' as const, label: '发通知' },
  { key: 'sent' as const, label: '我发出的' },
  { key: 'inbox' as const, label: '我收到的' },
]

// ---- 我发出的 ----
const sent = ref<AppNotice[]>([])
const loadingSent = ref(false)

async function loadSent() {
  loadingSent.value = true
  try {
    sent.value = await listSentNotices()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载发送记录失败')
  } finally {
    loadingSent.value = false
  }
}

async function onWithdraw(row: AppNotice) {
  try {
    await withdrawNotice(row.id)
    message.success('已撤回')
    await loadSent()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '撤回失败')
  }
}

/** 发送成功：刷新「我发出的」并切过去，让发送人立刻看到记录与回执入口。 */
async function onSent() {
  await loadSent()
  tab.value = 'sent'
}

// ---- 回执 ----
const statsShow = ref(false)
const statsLoading = ref(false)
const stats = ref<NoticeStats | null>(null)
const statsTitle = ref('')

async function openStats(row: AppNotice) {
  statsTitle.value = row.title
  stats.value = null
  statsShow.value = true
  statsLoading.value = true
  try {
    stats.value = await noticeStats(row.id)
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载回执失败')
  } finally {
    statsLoading.value = false
  }
}

// ---- 我收到的 ----
const inbox = ref<AppNotice[]>([])
const loadingInbox = ref(false)
/** 首页之后是否还有更早的通知；滚到底自动续拉 */
const inboxHasMore = ref(false)
const inboxLoadingMore = ref(false)

async function loadInbox() {
  loadingInbox.value = true
  try {
    const data = await listMyNotices(wardCode.value)
    inbox.value = data.items || []
    inboxHasMore.value = data.hasMore === true
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载收件箱失败')
  } finally {
    loadingInbox.value = false
  }
}

/** 滚到底续拉更早一页：游标 = 当前最后一条 id；按 id 去重追加。 */
async function loadMoreInbox() {
  if (inboxLoadingMore.value || !inboxHasMore.value) return
  const last = inbox.value[inbox.value.length - 1]
  if (!last) return
  inboxLoadingMore.value = true
  try {
    const data = await listMyNotices(wardCode.value, { beforeId: last.id })
    const seen = new Set(inbox.value.map((it) => it.id))
    for (const it of data.items || []) {
      if (!seen.has(it.id)) inbox.value.push(it)
    }
    inboxHasMore.value = data.hasMore === true
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载更多失败')
  } finally {
    inboxLoadingMore.value = false
  }
}

const SCROLL_BOTTOM_GAP = 24

/** NDataTable 的 @scroll 是表体滚动事件（naive use-scroll 转发原生事件）。 */
function onInboxScroll(e: Event) {
  const el = e.target as HTMLElement | null
  if (!el) return
  if (el.scrollTop + el.clientHeight >= el.scrollHeight - SCROLL_BOTTOM_GAP) void loadMoreInbox()
}

// ---- 表格 ----
const scopeText = (s: string) => ({ ALL: '全院', WARD: '病区', LIST: '指定人' })[s] ?? s

const levelTag = (level: string) =>
  level === 'IMPORTANT'
    ? h(NTag, { type: 'error', size: 'small' }, { default: () => '重要' })
    : h(NTag, { size: 'small' }, { default: () => '普通' })

const sentColumns: DataTableColumns<AppNotice> = [
  { title: '标题', key: 'title', width: 220, ellipsis: { tooltip: true } },
  {
    title: '正文',
    key: 'content',
    minWidth: 180,
    ellipsis: { tooltip: true },
    render: (r) => (r.content ? r.content.replace(/\s+/g, ' ').trim() : '—'),
  },
  { title: '级别', key: 'level', width: 64, render: (r) => levelTag(r.level) },
  { title: '范围', key: 'scope', width: 90, render: (r) => scopeText(r.scope) },
  {
    title: '大屏',
    key: 'screenEnabled',
    width: 56,
    render: (r) =>
      r.screenEnabled ? h(NTag, { type: 'info', size: 'small' }, { default: () => '是' }) : '—',
  },
  { title: '发送时间', key: 'createTime', width: 140 },
  {
    title: '状态',
    key: 'withdrawn',
    width: 64,
    render: (r) => (r.withdrawn ? '已撤回' : '有效'),
  },
  {
    title: '操作',
    key: 'actions',
    width: 110,
    align: 'right',
    render: (r) =>
      h(NSpace, { size: 8 }, {
        default: () => [
          h(
            NButton,
            { size: 'tiny', text: true, type: 'primary', onClick: () => openStats(r) },
            { default: () => '回执' },
          ),
          r.withdrawn
            ? null
            : h(
                NButton,
                { size: 'tiny', text: true, type: 'error', onClick: () => onWithdraw(r) },
                { default: () => '撤回' },
              ),
        ],
      }),
  },
]

const inboxColumns: DataTableColumns<AppNotice> = [
  { title: '标题', key: 'title', width: 220, ellipsis: { tooltip: true } },
  {
    title: '正文',
    key: 'content',
    minWidth: 200,
    ellipsis: { tooltip: true },
    render: (r) => (r.content ? r.content.replace(/\s+/g, ' ').trim() : '—'),
  },
  { title: '级别', key: 'level', width: 64, render: (r) => levelTag(r.level) },
  { title: '发送人', key: 'createName', width: 90, render: (r) => r.createName || r.createBy || '—' },
  { title: '时间', key: 'createTime', width: 140 },
  {
    title: '状态',
    key: 'read',
    width: 70,
    render: (r) => (r.ackAt ? '已确认' : r.read ? '已读' : '未读'),
  },
]

onMounted(async () => {
  // 先拿业务病区 code，再拉收件箱；否则 useWorkingWard.wardCode 为空，
  // 顶部虽有病区名称，发送时仍会误报「未选择工作病区」。
  await loadWards()
  await Promise.all([loadSent(), loadInbox()])
})
</script>

<template>
  <div class="page">
    <div class="toolbar">
      <div class="seg">
        <button
          v-for="t in tabs"
          :key="t.key"
          type="button"
          class="seg-btn"
          :class="{ active: tab === t.key }"
          @click="tab = t.key"
        >
          {{ t.label }}
        </button>
      </div>
      <div class="right">
        <NButton v-if="tab === 'sent'" size="small" :loading="loadingSent" @click="loadSent">
          刷新
        </NButton>
        <NButton v-else-if="tab === 'inbox'" size="small" :loading="loadingInbox" @click="loadInbox">
          刷新
        </NButton>
      </div>
    </div>

    <div class="body">
      <NoticeCenterSendForm v-if="tab === 'send'" @sent="onSent" />

      <NDataTable
        v-else-if="tab === 'sent'"
        :columns="sentColumns"
        :data="sent"
        :loading="loadingSent"
        :row-key="(r: AppNotice) => r.id"
        :bordered="false"
        size="small"
        flex-height
      >
        <template #empty>
          <div class="empty">暂无发送记录</div>
        </template>
      </NDataTable>

      <div v-else class="inbox-wrap">
        <NDataTable
          :columns="inboxColumns"
          :data="inbox"
          :loading="loadingInbox"
          :row-key="(r: AppNotice) => r.id"
          :bordered="false"
          size="small"
          flex-height
          @scroll="onInboxScroll"
        />
        <div v-if="inboxLoadingMore || (inbox.length && !inboxHasMore)" class="load-more">
          {{ inboxLoadingMore ? '加载中…' : '已经到底了' }}
        </div>
      </div>
    </div>

    <NModal
      v-model:show="statsShow"
      preset="card"
      :title="`回执 · ${statsTitle}`"
      style="width: 720px; max-width: 92vw"
    >
      <NSpin :show="statsLoading">
        <div v-if="stats" class="stats">
          <div class="stats-summary">
            <div class="stats-row">
              <span>级别</span><b>{{ stats.level === 'IMPORTANT' ? '重要' : '普通' }}</b>
            </div>
            <div class="stats-row">
              <span>范围</span><b>{{ scopeText(stats.scope) }}</b>
            </div>
            <div class="stats-row">
              <span>收件人数</span><b>{{ stats.total ?? '随人员变动（不固定）' }}</b>
            </div>
            <div class="stats-row">
              <span>已读</span><b>{{ stats.read }}</b>
            </div>
            <div v-if="stats.level === 'IMPORTANT'" class="stats-row">
              <span>已确认</span><b>{{ stats.acked }}</b>
            </div>
          </div>

          <template v-if="stats.level === 'IMPORTANT'">
            <div class="stats-people">
              <div class="people-card">
                <div class="people-title ok">
                  已确认（{{ stats.acked }}）
                </div>
                <NScrollbar v-if="stats.ackedUsers.length" class="people-list">
                  <div v-for="u in stats.ackedUsers" :key="u.empNo" class="person-row">
                    <span class="person-name">{{ u.name }}<em>{{ u.empNo }}</em></span>
                    <span class="person-time">{{ u.at ?? '—' }}</span>
                  </div>
                </NScrollbar>
                <div v-else class="stats-empty">暂无确认</div>
              </div>
              <div class="people-card">
                <div class="people-title warn">
                  未确认（{{ stats.pendingCount }}）
                </div>
                <NScrollbar v-if="stats.pendingUsers.length" class="people-list">
                  <div v-for="u in stats.pendingUsers" :key="u.empNo" class="person-row">
                    <span class="person-name">{{ u.name }}<em>{{ u.empNo }}</em></span>
                    <span class="person-time">未确认</span>
                  </div>
                </NScrollbar>
                <div v-else class="stats-empty">全部已确认</div>
              </div>
            </div>
            <div class="stats-note">
              未确认名单按当前在职、在收件范围内的人员计算；人员调岗后名单可能变化。
              <template v-if="stats.receiptTruncated">名单较多，仅展示前 50 人。</template>
            </div>
          </template>
          <div v-else class="stats-note">普通消息没有确认动作，仅统计已读人数。</div>
        </div>
      </NSpin>
    </NModal>
  </div>
</template>

<style scoped src="./NoticeCenterView.css"></style>
