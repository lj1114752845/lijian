<script setup lang="ts">
/**
 * 本日交班单横向选择条（一天仅数班，不占侧栏）。
 */
import { NTag } from 'naive-ui'
import { shiftStatusLabel, shiftStatusType, type HandShiftSummary } from '../../types/handover'

defineProps<{
  shifts: HandShiftSummary[]
  activeId: number | null | undefined
  shiftDisplayName: (s: HandShiftSummary) => string
}>()

const emit = defineEmits<{
  (e: 'open', id: number): void
}>()

</script>

<template>
  <div class="shift-strip">
    <span class="strip-label">本日交班单</span>
    <span v-if="!shifts.length" class="strip-empty muted">暂无交班单，可开本班交班</span>
    <button
      v-for="s in shifts"
      :key="s.id"
      type="button"
      class="shift-chip"
      :class="{ active: activeId === s.id }"
      @click="emit('open', s.id)"
    >
      <strong>{{ shiftDisplayName(s) }}</strong>
      <NTag size="small" :type="shiftStatusType(s.status)">
        {{ shiftStatusLabel[s.status] ?? s.status }}
      </NTag>
      <span class="chip-meta">在院 {{ s.inCount }} · 重点 {{ s.criticalCount }}</span>
      <span class="chip-meta">{{ s.fromName || '—' }} → {{ s.toName || '待接班' }}</span>
    </button>
  </div>
</template>

<style scoped>
.shift-strip {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 10px;
  overflow-x: auto;
  padding: 10px 12px;
  background: var(--color-surface);
  border-radius: 12px;
  box-shadow: 0 8px 20px var(--card-shadow);
}

.strip-label {
  flex-shrink: 0;
  font-weight: 700;
  font-size: 15px;
  color: var(--color-text);
}

.strip-empty {
  font-size: 13px;
}

.muted {
  color: var(--color-text-muted);
}

.shift-chip {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: transparent;
  cursor: pointer;
  color: var(--color-text);
  font: inherit;
  font-size: 14px;
}

.shift-chip:hover {
  background: rgba(var(--color-primary-rgb), 0.12);
  border-color: rgba(var(--color-primary-rgb), 0.4);
}

.shift-chip.active {
  background: rgba(var(--color-primary-rgb), 0.18);
  border-color: rgba(var(--color-primary-rgb), 0.55);
}

.chip-meta {
  font-size: 12px;
  color: var(--color-text-secondary);
  white-space: nowrap;
}
</style>
