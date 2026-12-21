<script setup lang="ts">
/**
 * 「录入记录」弹窗：该业务日全部录入时点（或日项目），点一条回填到表单。
 * 回填动作由页面处理（写入草稿仍属录入会话）。
 */
import { computed } from 'vue'
import { NEmpty, NModal, NSpin, NTag } from 'naive-ui'
import type { VitalGroup, VitalGroupKind } from '../../api/vitals'
import NurseLoading from '../../components/NurseLoading.vue'
import { formatLastUpdateTime, historyTimeLabel } from './format'

const props = defineProps<{
  show: boolean
  title: string
  /** 打开时锁定的查询日 */
  queryDate: string
  kind: VitalGroupKind
  groups: VitalGroup[]
  loading: boolean
  emptyText: string
}>()

const emit = defineEmits<{
  (e: 'update:show', v: boolean): void
  (e: 'pick', g: VitalGroup): void
}>()

const open = computed({
  get: () => props.show,
  set: (v: boolean) => emit('update:show', v),
})
</script>

<template>
  <NModal v-model:show="open" preset="card" :title="title" style="width: min(520px, 94vw)">
    <p class="hist-tip">
      查询范围：业务日 {{ queryDate || '—' }}
      {{ kind === 'DAY' ? '的日项目' : '的全部体征时点' }}。
      点击一条回填到表单，保存仍写入新组，旧记录保留。
    </p>
    <NSpin :show="loading" :rotate="false" :size="72">
      <template #icon><NurseLoading :size="72" text="" bare /></template>
      <template #description>加载中…</template>
      <NEmpty v-if="!groups.length && !loading" :description="emptyText" />
      <ul v-else class="hist-list">
        <li
          v-for="g in groups"
          :key="g.groupId"
          class="hist-item hist-item-click"
          @click="emit('pick', g)"
        >
          <div class="hist-main">
            <NTag v-if="kind === 'SLOT' && g.hour != null" size="tiny" type="info">
              {{ historyTimeLabel(g) }}
            </NTag>
            <span class="hist-summary">{{ g.summary }}</span>
            <NTag v-if="g.latest" size="tiny" type="success">最新</NTag>
          </div>
          <div class="hist-meta">
            {{ g.createName || '—' }}
            ·
            {{ formatLastUpdateTime(g.recordTime) }}
            · 点击回填
          </div>
        </li>
      </ul>
    </NSpin>
  </NModal>
</template>

<style scoped>
.hist-tip {
  margin: 0 0 10px;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.hist-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 60vh;
  overflow: auto;
}
.hist-item {
  padding: 10px 12px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: var(--card-hover-bg, var(--color-page));
}
.hist-item-click {
  cursor: pointer;
  transition: border-color 0.15s ease, background 0.15s ease;
}
.hist-item-click:hover {
  border-color: var(--color-primary);
  background: var(--color-surface);
}
.hist-main {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.hist-summary {
  font-weight: 500;
  color: var(--color-text);
}
.hist-meta {
  margin-top: 4px;
  font-size: 12px;
  color: var(--color-text-secondary);
}
</style>
