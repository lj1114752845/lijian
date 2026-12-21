<script setup lang="ts">
import { computed, ref } from 'vue'
import { NEmpty, NModal, NScrollbar } from 'naive-ui'
import type { TimelineItem } from '../api/timeline'
import {
  buildTimelineBoard,
  formatClock,
  timelineCategoryMeta,
  timelineChipTone,
  timelineStatusLabel,
  type TimelineMode,
} from '../utils/timeline'

const props = defineProps<{
  mode: TimelineMode
  /** 当前小时整点（服务器返回），仅用于高亮「当前小时」列 */
  startTime: string
  items: TimelineItem[]
}>()

const NURSE_LEGEND = ['his_task', 'his_surgery_notice', 'patrol', 'sheet']
const BEDSIDE_LEGEND = ['MED_ORAL', 'MED_INJECT', 'INFUSION', 'SKIN', 'SPECIMEN', 'CARE_OP', 'CARE_OP_SCAN']

const board = computed(() => buildTimelineBoard(props.items, props.startTime))
const columns = computed(() => board.value.columns)
const rows = computed(() => board.value.rows)

/** 列数随任务实际占用的小时动态变化，不再固定 24 列。 */
const gridStyle = computed(() => ({
  gridTemplateColumns: `repeat(${Math.max(columns.value.length, 1)}, var(--tl-col-w))`,
}))

const legend = computed(() =>
  (props.mode === 'nurse' ? NURSE_LEGEND : BEDSIDE_LEGEND).map((key) => ({
    key,
    ...timelineCategoryMeta(props.mode, key),
  })),
)

function metaOf(item: TimelineItem) {
  return timelineCategoryMeta(props.mode, item.category)
}

const detailShow = ref(false)
const detailItem = ref<TimelineItem | null>(null)

function openDetail(item: TimelineItem) {
  detailItem.value = item
  detailShow.value = true
}

const detailRows = computed(() => {
  const item = detailItem.value
  if (!item) return []
  return [
    { label: '类别', value: timelineCategoryMeta(props.mode, item.category).label },
    { label: '病人', value: [item.bedNo, item.patientName].filter(Boolean).join(' ') || item.cureNo },
    { label: '内容', value: item.title || '—' },
    { label: '计划时间', value: formatClock(item.planTime) },
    { label: '状态', value: timelineStatusLabel(props.mode, item.status) },
    { label: '责任人', value: item.assigneeName || '—' },
    { label: '逾期', value: item.overdue ? '已逾期' : '否' },
  ]
})
</script>

<template>
  <div class="timeline">
    <div class="timeline-legend">
      <span v-for="cat in legend" :key="cat.key" class="legend-item">
        <i class="legend-dot" :style="{ background: cat.color }" />
        {{ cat.label }}
      </span>
    </div>

    <div v-if="!rows.length" class="timeline-empty">
      <NEmpty description="暂无可展示的任务" />
    </div>

    <NScrollbar v-else class="tl-scroll" x-scrollable>
      <div class="tl-header">
        <div class="tl-corner">病人</div>
        <div class="tl-hours" :style="gridStyle">
          <div
            v-for="col in columns"
            :key="col.key"
            class="tl-hour"
            :class="{ now: col.current }"
          >
            <span v-if="col.dateLabel" class="hour-date">{{ col.dateLabel }}</span>
            <span class="hour-time">{{ col.label }}</span>
          </div>
        </div>
      </div>

      <div v-for="row in rows" :key="row.key" class="tl-row">
        <div class="tl-patient">
          <span class="tl-bed">{{ row.bedNo ? `${row.bedNo}床` : '—' }}</span>
          <span class="tl-name" :title="row.patientName || row.cureNo">{{ row.patientName || row.cureNo }}</span>
        </div>
        <div class="tl-cells" :style="gridStyle">
          <div
            v-for="col in columns"
            :key="col.key"
            class="tl-cell"
            :class="{ now: col.current }"
          >
            <button
              v-for="item in row.cells[col.key] ?? []"
              :key="item.id"
              type="button"
              class="tl-chip"
              :class="[timelineChipTone(item.status), { overdue: item.overdue }]"
              :style="{ borderLeftColor: metaOf(item).color }"
              :title="`${metaOf(item).label} · ${item.title}`"
              @click="openDetail(item)"
            >
              <span class="chip-head">
                <span class="chip-cat" :style="{ color: metaOf(item).color }">{{ metaOf(item).label }}</span>
                <span v-if="!item.planTime" class="chip-flag">未排期</span>
              </span>
              <span class="chip-title">{{ item.title || '—' }}</span>
            </button>
          </div>
        </div>
      </div>
    </NScrollbar>

    <NModal v-model:show="detailShow" preset="card" style="width: 440px" title="任务详情">
      <dl class="detail-list">
        <template v-for="row in detailRows" :key="row.label">
          <dt>{{ row.label }}</dt>
          <dd :class="{ warn: row.label === '逾期' && row.value === '已逾期' }">{{ row.value }}</dd>
        </template>
      </dl>
      <p class="detail-hint">时间轴为只读视图，执行请到对应列表 / PDA。</p>
    </NModal>
  </div>
</template>

<style scoped src="./TimelineGrid.css"></style>
