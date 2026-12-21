<script setup lang="ts">
import { h, onMounted, ref } from 'vue'
import { NButton, NDataTable, NSpace, NTag, useMessage } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import {
  getSendScope,
  listSent,
  stats as fetchStats,
  withdraw,
  type NoticeSendScope,
  type NoticeStats,
  type SentNotice,
} from '../api/notices'
import { ApiError } from '../api/http'
import NoticeBroadcastSendForm from './NoticeBroadcastSendForm.vue'
import NoticeBroadcastStatsModal from './NoticeBroadcastStatsModal.vue'

/**
 * 质控发通知：分段 tab 与护理端「通知管理」同构——
 * 发通知（NoticeBroadcastSendForm）/ 我发出的（含回执、撤回）。
 * 范围与权限由后端强校验；前端只提供入口与「发送前预览人数」。
 */
const message = useMessage()

const tab = ref<'send' | 'sent'>('send')
const tabs = [
  { key: 'send' as const, label: '发通知' },
  { key: 'sent' as const, label: '我发出的' },
]

// ---- 发送范围（病区下拉 + 全院开关），表单与列表共用 ----
const scopeRef = ref<NoticeSendScope>({ all: false, wards: [] })

async function loadScope() {
  try {
    scopeRef.value = await getSendScope()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载发送范围失败')
  }
}

// ---- 我发出的 ----
const sent = ref<SentNotice[]>([])
const loadingSent = ref(false)

async function loadSent() {
  loadingSent.value = true
  try {
    sent.value = await listSent()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载发送记录失败')
  } finally {
    loadingSent.value = false
  }
}

async function onWithdraw(row: SentNotice) {
  try {
    await withdraw(row.id)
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

async function openStats(row: SentNotice) {
  statsTitle.value = row.title
  stats.value = null
  statsShow.value = true
  statsLoading.value = true
  try {
    stats.value = await fetchStats(row.id)
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载回执失败')
  } finally {
    statsLoading.value = false
  }
}

// ---- 表格 ----
const scopeText = (s: string) => ({ ALL: '全院', WARD: '病区', LIST: '指定人' })[s] ?? s

const wardText = (code: string | null) => {
  if (!code) return ''
  const hit = scopeRef.value.wards.find((w) => w.code === code)
  return hit ? hit.name : code
}

const levelTag = (level: string) =>
  level === 'IMPORTANT'
    ? h(NTag, { type: 'error', size: 'small' }, { default: () => '重要' })
    : h(NTag, { size: 'small' }, { default: () => '普通' })

const columns: DataTableColumns<SentNotice> = [
  { title: '标题', key: 'title', width: 220, ellipsis: { tooltip: true } },
  {
    title: '正文',
    key: 'content',
    minWidth: 180,
    ellipsis: { tooltip: true },
    render: (r) => (r.content ? r.content.replace(/\s+/g, ' ').trim() : '—'),
  },
  { title: '级别', key: 'level', width: 64, render: (r) => levelTag(r.level) },
  {
    title: '范围',
    key: 'scope',
    width: 100,
    ellipsis: { tooltip: true },
    render: (r) => (r.scope === 'WARD' ? wardText(r.wardCode) || '病区' : scopeText(r.scope)),
  },
  {
    title: '大屏',
    key: 'screenEnabled',
    width: 56,
    render: (r) =>
      r.screenEnabled ? h(NTag, { type: 'info', size: 'small' }, { default: () => '是' }) : '—',
  },
  { title: '发送时间', key: 'createTime', width: 135 },
  {
    title: '状态',
    key: 'withdrawn',
    width: 64,
    render: (r) => (r.withdrawn ? '已撤回' : '有效'),
  },
  {
    title: '操作',
    key: 'actions',
    width: 108,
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

onMounted(async () => {
  await Promise.all([loadScope(), loadSent()])
})
</script>

<template>
  <div class="page">
    <div class="toolbar">
      <div class="seg" role="tablist" aria-label="通知视图">
        <button
          v-for="t in tabs"
          :key="t.key"
          type="button"
          role="tab"
          class="seg-btn"
          :class="{ active: tab === t.key }"
          :aria-selected="tab === t.key"
          @click="tab = t.key"
        >
          {{ t.label }}
        </button>
      </div>
      <div class="right">
        <NButton v-if="tab === 'sent'" size="small" :loading="loadingSent" @click="loadSent">
          刷新
        </NButton>
      </div>
    </div>

    <div class="body">
      <NoticeBroadcastSendForm
        v-if="tab === 'send'"
        :all="scopeRef.all"
        :wards="scopeRef.wards"
        @sent="onSent"
      />

      <NDataTable
        v-else
        :columns="columns"
        :data="sent"
        :loading="loadingSent"
        :row-key="(r: SentNotice) => r.id"
        :bordered="false"
        size="small"
        flex-height
      >
        <template #empty>
          <div class="empty">暂无发送记录</div>
        </template>
      </NDataTable>
    </div>

    <NoticeBroadcastStatsModal
      v-model:show="statsShow"
      :stats="stats"
      :loading="statsLoading"
      :title="statsTitle"
    />
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
  min-width: 0;
  height: 100%;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  overflow: hidden;
  background: var(--color-surface);
}

.toolbar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 16px;
  border-bottom: 1px solid var(--color-border);
}

.seg {
  display: flex;
  gap: 4px;
  padding: 2px;
  border-radius: 8px;
  background: rgba(var(--color-primary-rgb), 0.08);
}

.seg-btn {
  border: none;
  background: transparent;
  padding: 5px 14px;
  border-radius: 6px;
  font-size: 13px;
  color: var(--color-text-muted);
  cursor: pointer;
  transition: all 0.15s;
}

.seg-btn:hover {
  color: var(--color-primary);
}

.seg-btn.active {
  background: var(--color-surface);
  color: var(--color-primary);
  font-weight: 600;
  box-shadow: 0 0 0 1px rgba(var(--color-primary-rgb), 0.28);
}

.right {
  display: flex;
  flex-shrink: 0;
  align-items: center;
  gap: 8px;
}

.body {
  flex: 1;
  min-height: 0;
  padding: 16px;
  display: flex;
  flex-direction: column;
}

.body > .n-data-table {
  flex: 1;
  height: 100%;
}

.empty {
  padding: 48px 0;
  text-align: center;
  color: var(--color-text-muted);
  font-size: 13px;
}
</style>
