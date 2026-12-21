<script setup lang="ts">
import { NButton, NTag } from 'naive-ui'
import { formatDateTime } from '../../utils/format'
import {
  applyStatusTagType,
  applyStatusText,
  groupCanReview,
  groupClosed,
  groupHasClosed,
  groupHead,
  groupReviewLabel,
  hisOrderStatusTagType,
  hisOrderStatusText,
  isLabExamClass,
  longTempText,
  orderClassText,
  type OrderGroup,
} from '../../utils/orderDisplay'

const props = defineProps<{
  group: OrderGroup
  actingKey: string | null
}>()

const emit = defineEmits<{
  approve: [group: OrderGroup]
  reject: [group: OrderGroup]
}>()
</script>

<template>
  <article class="combo">
    <header class="combo-head">
      <div class="combo-meta">
        <NTag size="small" :bordered="false" type="default">
          {{ orderClassText(groupHead(props.group).orderClass) }}
        </NTag>
        <NTag
          v-if="longTempText(groupHead(props.group).longTempFlag) !== '—'"
          size="small"
          :bordered="false"
          :type="(groupHead(props.group).longTempFlag || '').toUpperCase() === 'LONG' ? 'info' : 'warning'"
        >
          {{ longTempText(groupHead(props.group).longTempFlag) }}
        </NTag>
        <span>{{ groupHead(props.group).routeName || '—' }}</span>
        <span>{{ groupHead(props.group).freqName || '—' }}</span>
        <span v-if="props.group.recipeId" class="muted">处方 {{ props.group.recipeId }}</span>
        <span v-if="props.group.comboId && props.group.lines.length > 1" class="muted">成组 {{ props.group.comboId }}</span>
      </div>
      <NTag size="small" :type="groupReviewLabel(props.group).type" :bordered="false">
        {{ groupReviewLabel(props.group).text }}
      </NTag>
    </header>
    <ul class="combo-lines" :class="{ 'is-combo': props.group.lines.length > 1 }">
      <li v-for="(line, i) in props.group.lines" :key="line.hisOrderId" class="line">
        <i v-if="props.group.lines.length > 1" class="brace" :class="{ first: i === 0, last: i === props.group.lines.length - 1 }" />
        <div class="line-body">
          <div class="item-name">{{ line.itemName || '—' }}</div>
          <div v-if="line.reviewChanged && line.reviewPriorItem && line.reviewPriorItem !== line.itemName" class="muted">
            原：{{ line.reviewPriorItem }}
          </div>
        </div>
        <div class="dose">{{ [line.dose, line.doseUnit].filter(Boolean).join('') || '—' }}</div>
        <div class="status">
          <NTag
            v-if="hisOrderStatusTagType(line.orderStatus)"
            size="small"
            :type="hisOrderStatusTagType(line.orderStatus)!"
            :bordered="false"
          >
            {{ hisOrderStatusText(line.orderStatus) }}
          </NTag>
          <span v-else class="muted">{{ hisOrderStatusText(line.orderStatus) }}</span>
          <NTag
            v-if="isLabExamClass(line.orderClass) && applyStatusText(line.applyStatus)"
            size="small"
            :type="applyStatusTagType(line.applyStatus)"
            :bordered="false"
            :title="line.applyStatusRaw ? `原始码 ${line.applyStatusRaw}` : ''"
          >
            {{ applyStatusText(line.applyStatus) }}
          </NTag>
        </div>
        <div class="muted time">{{ line.orderTime ? formatDateTime(line.orderTime) : '—' }}</div>
      </li>
    </ul>
    <footer class="combo-actions">
      <template v-if="groupClosed(props.group)">
        <span class="muted">已作废/停止，不能审核</span>
      </template>
      <template v-else-if="groupHasClosed(props.group)">
        <span class="muted">组内已有停止/作废，不能整组过</span>
      </template>
      <template v-else-if="groupCanReview(props.group)">
        <div class="review-btns">
          <NButton
            type="primary"
            size="small"
            :disabled="props.actingKey === props.group.key"
            :loading="props.actingKey === props.group.key"
            @click="emit('approve', props.group)"
          >
            {{ props.group.lines.some((r) => r.reviewChanged) ? '重新审核' : '通过' }}
          </NButton>
          <NButton
            type="error"
            size="small"
            :disabled="props.actingKey === props.group.key"
            @click="emit('reject', props.group)"
          >
            退回
          </NButton>
        </div>
      </template>
      <span v-else class="muted">{{ groupHead(props.group).reviewerName || '—' }}</span>
    </footer>
  </article>
</template>

<style scoped>
.muted {
  color: var(--color-text-muted);
  font-size: 12px;
}
.combo {
  border: 1px solid var(--color-border);
  border-radius: 8px;
  padding: 8px 10px 6px;
}
.combo-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}
.combo-actions {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 8px;
  margin-top: 4px;
}
.review-btns {
  display: flex;
  align-items: center;
  gap: 8px;
}
.combo-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 13px;
}
.combo-lines {
  list-style: none;
  margin: 8px 0;
  padding: 0;
}
.line {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 90px 88px 150px;
  gap: 8px;
  align-items: start;
  padding: 4px 0;
}
.is-combo .line {
  grid-template-columns: 12px minmax(0, 1fr) 90px 88px 150px;
}
.item-name {
  overflow-wrap: anywhere;
}
.brace {
  display: block;
  width: 8px;
  height: 100%;
  border-left: 2px solid var(--color-border);
  min-height: 18px;
}
.brace.first {
  border-top: 2px solid var(--color-border);
  border-top-left-radius: 4px;
}
.brace.last {
  border-bottom: 2px solid var(--color-border);
  border-bottom-left-radius: 4px;
}
.dose,
.status,
.time {
  font-size: 13px;
}
</style>
