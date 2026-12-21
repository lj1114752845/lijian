<script setup lang="ts">
/**
 * 系统关注项面板（业务：本班需要提醒的异常，点条目直接选中病人）。
 * 只读聚合；DRAFT 状态可手动「重新汇总」。
 */
import { NButton, NEmpty, NScrollbar } from 'naive-ui'
import NurseLoading from '../../components/NurseLoading.vue'
import type { HandFocus, HandFocusItem, HandShiftDetail } from '../../types/handover'

defineProps<{
  show: boolean
  detail: HandShiftDetail | null
  focus: HandFocus | null
  loadingFocus: boolean
  focusWindowText: string
  focusGeneratedText: string
  focusLevelColor: (level: string) => string
  pickFocusPatient: (item: HandFocusItem) => void
  onRefreshFocus: () => void
}>()

const emit = defineEmits<{ (e: 'update:show', v: boolean): void }>()
</script>

<template>
          <!-- 关注项是交班输入：放病人栏顶部，点条目直接选中下方病人 -->
          <div class="focus-strip">
            <button type="button" class="focus-strip-head" @click="emit('update:show', !show)">
              <span class="aux-title">系统关注项</span>
              <span v-if="focus" class="aux-count" :class="{ warn: focus.items.length > 0 }">
                {{ focus.items.length }} 项
              </span>
              <span class="aux-toggle muted">{{ show ? '▲' : '▼' }}</span>
            </button>
            <div v-if="show" class="focus-strip-body">
              <div class="focus-head-actions">
                <span v-if="focus" class="focus-meta">{{ focusWindowText }}</span>
                <NButton
                  v-if="detail?.shift.status === 'DRAFT' && focus"
                  size="tiny"
                  secondary
                  :loading="loadingFocus"
                  @click="onRefreshFocus"
                >
                  重新汇总
                </NButton>
              </div>
              <NurseLoading v-if="loadingFocus && !focus" :size="56" text="加载中…" />
              <template v-else-if="focus">
                <div class="focus-meta-line">
                  <span v-if="focusGeneratedText" class="muted">生成于 {{ focusGeneratedText }}</span>
                  <span v-if="focus.readonly" class="muted">已定格</span>
                  <span v-if="focus.skipped > 0" class="muted">跳过 {{ focus.skipped }} 条</span>
                </div>
                <NEmpty
                  v-if="!focus.items.length"
                  size="small"
                  :description="
                    focus.readonly && !focus.snapshot
                      ? '本班未生成关注项快照'
                      : '本班暂无关注项'
                  "
                />
                <NScrollbar v-else class="focus-scroll" :style="{ maxHeight: '200px' }">
                  <div class="focus-list">
                    <button
                      v-for="(item, idx) in focus.items"
                      :key="`${item.kind}-${item.sourceRef || 'i'}-${idx}`"
                      type="button"
                      class="focus-item"
                      :class="{
                        clickable: detail?.patients.some((p) => p.cureNo === item.cureNo),
                      }"
                      @click="pickFocusPatient(item)"
                    >
                      <span
                        class="focus-dot"
                        :style="{ background: focusLevelColor(item.level) }"
                      ></span>
                      <span class="focus-who">{{ item.bedNo || '—' }} {{ item.patientName }}</span>
                      <span class="focus-text" :title="item.detail || item.title">
                        {{ item.kindLabel || item.title }}
                      </span>
                    </button>
                  </div>
                </NScrollbar>
              </template>
              <div v-else class="focus-empty muted">暂无数据</div>
            </div>
          </div>
</template>

<style scoped>
.focus-strip {
  flex-shrink: 0;
  margin-bottom: 10px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  overflow: hidden;
}

.focus-strip-head {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 8px 10px;
  border: none;
  background: transparent;
  cursor: pointer;
  text-align: left;
  color: var(--color-text);
}
.focus-strip-body {
  padding: 4px 10px 10px;
  border-top: 1px solid var(--color-border);
}

.focus-scroll {
  max-height: 200px;
}
.aux-title {
  font-weight: 700;
  font-size: 14px;
}

.aux-count {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.aux-count.warn {
  color: var(--color-warning-text);
  font-weight: 700;
}

.aux-toggle {
  margin-left: auto;
  font-size: 12px;
}
.focus-head-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

/* 基础 flex 替代 NSpace（间距对齐 naive-ui medium: 行8px 列12px） */
.toolbar-space {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 12px;
}
.focus-meta {
  font-size: 12px;
  color: var(--color-text-secondary);
  white-space: nowrap;
}

.focus-meta-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin: 6px 0;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.focus-empty {
  padding: 10px 0;
  font-size: 13px;
}

.focus-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.focus-item {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 5px 6px;
  border: none;
  border-radius: 6px;
  background: transparent;
  text-align: left;
  color: var(--color-text);
}

.focus-item.clickable {
  cursor: pointer;
}
.focus-item.clickable:hover {
  background: rgba(32, 128, 240, 0.08);
}

.focus-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: 0 0 auto;
}
.focus-who {
  flex: 0 0 auto;
  max-width: 160px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
}

.focus-text {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.focus-time {
  flex: 0 0 auto;
  font-size: 12px;
  white-space: nowrap;
}

.patient-item {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 4px;
  padding: 10px 12px;
  margin-bottom: 8px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-surface);
}
</style>
