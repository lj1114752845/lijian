<script setup lang="ts">
/**
 * 「从出入量文书拉取」弹窗：选时间区间 → 勾选记录 → 汇总写入日项目草稿。
 * 交互状态由 useIoPull 持有，本组件只负责渲染与转发操作。
 */
import {
  NAlert,
  NButton,
  NCheckbox,
  NDatePicker,
  NEmpty,
  NModal,
  NScrollbar,
  NSpin,
} from 'naive-ui'
import NurseLoading from '../../components/NurseLoading.vue'
import { formatDateTime } from '../../utils/format'
import type { useIoPull } from './useIoPull'

defineProps<{
  io: ReturnType<typeof useIoPull>
}>()
</script>

<template>
  <NModal
    :show="io.ioModalOpen.value"
    @update:show="(v) => (io.ioModalOpen.value = v)"
    preset="card"
    title="从出入量文书拉取"
    style="width: min(720px, 96vw)"
    :mask-closable="false"
  >
    <div class="io-modal">
      <div class="io-modal-bar">
        <span class="io-modal-lab">时间区间</span>
        <NDatePicker
          :value="io.ioRangeMs.value"
          type="datetimerange"
          clearable
          :disabled="io.pullingIo.value"
          style="flex: 1; min-width: 0"
          @update:value="io.onIoRangeChange"
        />
        <NButton
          size="small"
          :loading="io.pullingIo.value"
          :disabled="!io.ioRangeMs.value"
          @click="io.loadIoList"
        >
          查询
        </NButton>
      </div>
      <div v-if="io.ioSheetCode.value" class="io-modal-meta">
        文书 {{ io.ioSheetCode.value }} · 仅列出有总入/总出/尿量/大便/引流的记录
      </div>
      <NAlert
        v-if="io.ioSelectedSum.value.stoolConflict"
        type="warning"
        :bordered="false"
        class="io-modal-alert"
      >
        勾选记录的大便文案不同，确认时采用最后一条
      </NAlert>
      <NAlert v-if="io.ioLoadError.value" type="error" :bordered="false" class="io-modal-alert">
        {{ io.ioLoadError.value }}
      </NAlert>
      <div class="io-modal-actions">
        <NButton size="tiny" quaternary @click="io.selectAllIo">全选</NButton>
        <NButton size="tiny" quaternary @click="io.clearIoSelection">清空</NButton>
      </div>
      <NSpin :show="io.pullingIo.value" :rotate="false" :size="72">
        <template #icon><NurseLoading :size="72" text="" bare /></template>
        <template #description>加载中…</template>
        <NEmpty v-if="!io.ioLines.value.length && !io.pullingIo.value" description="该区间无合计记录" />
        <NScrollbar v-else style="max-height: 360px">
          <ul class="io-line-list">
            <li v-for="l in io.ioLines.value" :key="l.recordId" class="io-line">
              <NCheckbox
                :checked="io.ioSelectedIds.value.includes(l.recordId)"
                @update:checked="(v) => io.toggleIoLine(l.recordId, !!v)"
              />
              <div class="io-line-body">
                <div class="io-line-main">
                  <span class="io-line-time">{{ formatDateTime(l.bizTime) }}</span>
                  <span class="io-line-who">{{ l.createName || '—' }}</span>
                </div>
                <div class="io-line-nums">
                  <span>入 {{ l.intakeMl ?? '—' }}</span>
                  <span>出 {{ l.outputMl ?? '—' }}</span>
                  <span>尿 {{ l.urineMl ?? '—' }}</span>
                  <span>大便 {{ l.stool || '—' }}</span>
                  <span>引流 {{ l.drainageMl ?? '—' }}</span>
                </div>
              </div>
            </li>
          </ul>
        </NScrollbar>
      </NSpin>
      <div class="io-modal-foot">
        <div class="io-sum">
          勾选合计：入
          <strong>{{ io.ioSelectedSum.value.intakeMl ?? '—' }}</strong>
          · 出
          <strong>{{ io.ioSelectedSum.value.outputMl ?? '—' }}</strong>
          · 尿
          <strong>{{ io.ioSelectedSum.value.urineMl ?? '—' }}</strong>
          · 大便
          <strong>{{ io.ioSelectedSum.value.stool ?? '—' }}</strong>
          · 引流
          <strong>{{ io.ioSelectedSum.value.drainageMl ?? '—' }}</strong>
          <span class="io-sum-n">（{{ io.ioSelectedIds.value.length }} 条）</span>
        </div>
        <div class="io-modal-foot-btns">
          <NButton @click="io.closeIoModal">取消</NButton>
          <NButton
            type="primary"
            :disabled="!io.ioSelectedIds.value.length"
            @click="io.confirmIoPull"
          >
            确认写入
          </NButton>
        </div>
      </div>
    </div>
  </NModal>
</template>

<style scoped>
.io-modal {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.io-modal-bar {
  display: flex;
  align-items: center;
  gap: 8px;
}
.io-modal-lab {
  font-size: 13px;
  color: var(--color-text-secondary);
  flex-shrink: 0;
}
.io-modal-meta {
  font-size: 12px;
  color: var(--color-text-muted);
}
.io-modal-alert {
  margin: 0;
}
.io-modal-actions {
  display: flex;
  gap: 4px;
}
.io-line-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
}
.io-line {
  display: flex;
  gap: 8px;
  padding: 6px 4px;
  border-bottom: 1px dashed var(--color-border);
}
.io-line-body {
  min-width: 0;
  flex: 1;
}
.io-line-main {
  display: flex;
  justify-content: space-between;
  gap: 8px;
}
.io-line-time {
  font-size: 13px;
  color: var(--color-text);
}
.io-line-who {
  font-size: 12px;
  color: var(--color-text-muted);
}
.io-line-nums {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.io-modal-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  border-top: 1px solid var(--color-border);
  padding-top: 8px;
}
.io-sum {
  font-size: 13px;
}
.io-sum-n {
  color: var(--color-text-muted);
}
.io-modal-foot-btns {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}
</style>
