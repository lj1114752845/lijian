<script setup lang="ts">
import { NModal, NScrollbar, NSpin } from 'naive-ui'
import type { NoticeStats } from '../api/notices'

/** 质控发通知 · 回执弹窗（NoticeBroadcastView 子组件）：已读/已确认计数 + 已确认/未确认名单。 */
const show = defineModel<boolean>('show', { required: true })

defineProps<{
  stats: NoticeStats | null
  loading: boolean
  title: string
}>()

const scopeText = (s: string) => ({ ALL: '全院', WARD: '病区', LIST: '指定人' })[s] ?? s
</script>

<template>
  <NModal v-model:show="show" preset="card" :title="`回执 · ${title}`" style="width: 720px; max-width: 92vw">
    <NSpin :show="loading">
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
              <div class="people-title ok">已确认（{{ stats.acked }}）</div>
              <NScrollbar v-if="stats.ackedUsers.length" class="people-list">
                <div v-for="u in stats.ackedUsers" :key="u.empNo" class="person-row">
                  <span class="person-name">{{ u.name }}<em>{{ u.empNo }}</em></span>
                  <span class="person-time">{{ u.at ?? '—' }}</span>
                </div>
              </NScrollbar>
              <div v-else class="stats-empty">暂无确认</div>
            </div>
            <div class="people-card">
              <div class="people-title warn">未确认（{{ stats.pendingCount }}）</div>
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
</template>

<style scoped>
.stats {
  display: flex;
  flex-direction: column;
  gap: 8px;
  font-size: 13px;
}

.stats-row {
  display: flex;
  justify-content: space-between;
  color: var(--color-text-secondary);
}

.stats-summary {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 4px 20px;
  padding-bottom: 10px;
  border-bottom: 1px solid var(--color-border);
}

.stats-people {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin-top: 12px;
}

.people-card {
  min-width: 0;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  overflow: hidden;
}

.people-title {
  padding: 8px 10px;
  font-weight: 600;
  font-size: 13px;
  background: rgba(var(--color-primary-rgb), 0.08);
}

.people-title.ok {
  color: var(--color-success-text);
}

.people-title.warn {
  color: var(--color-warning-text);
}

.people-list {
  max-height: 260px;
}

.person-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 10px;
  border-top: 1px solid var(--color-border);
  line-height: 1.4;
}

.person-row:first-child {
  border-top: 0;
}

.person-name {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.person-name em {
  margin-left: 6px;
  color: var(--color-text-muted);
  font-size: 12px;
  font-style: normal;
}

.person-time {
  flex-shrink: 0;
  color: var(--color-text-muted);
  font-size: 12px;
}

.stats-empty {
  padding: 16px 10px;
  color: var(--color-text-muted);
  font-size: 12px;
  text-align: center;
}

.stats-note {
  margin-top: 10px;
  color: var(--color-text-muted);
  font-size: 12px;
  line-height: 1.6;
}
</style>
