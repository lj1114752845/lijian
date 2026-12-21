<script setup lang="ts">
/**
 * 交班病人列表（业务：本班管哪些病人、点一个看交班内容）。
 * 只负责展示与选中；内容编辑在右侧详情。
 */
import { NIcon, NScrollbar, NTag } from 'naive-ui'
import { Female, Male } from '@vicons/ionicons5'
import type { HandShiftDetail } from '../../types/handover'

const props = defineProps<{
  detail: HandShiftDetail | null
  selectedId: number | null
  careBadgeStyle: (level: string) => Record<string, string>
  careBadgeText: (level: string) => string
  riskTagList: (raw: string) => string[]
  riskChipStyle: (tag: string) => Record<string, string>
}>()

const emit = defineEmits<{ (e: 'update:selectedId', v: number): void }>()

function pick(id: number) {
  emit('update:selectedId', id)
}
</script>

<template>
          <div class="pane-title">病人列表（{{ (detail?.patients ?? []).length }}）</div>
          <NScrollbar class="patient-scroll">
            <button
              v-for="p in detail?.patients ?? []"
              :key="p.id"
              type="button"
              class="patient-item"
              :class="{ active: props.selectedId === p.id }"
              @click="pick(p.id)"
            >
              <div class="patient-line">
                <span class="bed">{{ p.bedNo || '—' }}</span>
                <span class="name-wrap">
                  <span class="name">{{ p.patientName }}</span>
                  <NIcon
                    v-if="p.sex === '男' || p.sex === '女'"
                    class="gender-icon"
                    :class="p.sex === '女' ? 'female' : 'male'"
                    :component="p.sex === '女' ? Female : Male"
                  />
                </span>
                <span v-if="p.nurseLevel" class="care-badge" :style="careBadgeStyle(p.nurseLevel)">
                  {{ careBadgeText(p.nurseLevel) }}
                </span>
                <NTag v-if="p.category === 'DISCHARGE'" size="small">出院</NTag>
              </div>
              <div v-if="riskTagList(p.riskTags).length" class="patient-risk-row">
                <span
                  v-for="tag in riskTagList(p.riskTags)"
                  :key="tag"
                  class="risk-chip"
                  :style="riskChipStyle(tag)"
                >
                  {{ tag }}
                </span>
              </div>
            </button>
          </NScrollbar>
</template>

<style scoped>
.patient-pane .pane-title {
  flex-shrink: 0;
}

.patient-scroll {
  flex: 1;
  min-height: 0;
}
.pane-title {
  font-weight: 700;
  font-size: 16px;
  color: var(--color-text);
  margin-bottom: 12px;
}

/* 原生 button 默认黑字，暗色皮肤下看不见 */
.patient-item {
  display: block;
  width: 100%;
  text-align: left;
  border: 1px solid transparent;
  background: transparent;
  border-radius: 8px;
  padding: 12px;
  margin-bottom: 8px;
  cursor: pointer;
  color: var(--color-text);
  font: inherit;
  font-size: 15px;
}
.patient-item:hover {
  background: rgba(var(--color-primary-rgb), 0.12);
  border-color: rgba(var(--color-primary-rgb), 0.4);
}

.patient-item.active {
  background: rgba(var(--color-primary-rgb), 0.18);
  border-color: rgba(var(--color-primary-rgb), 0.55);
}
.patient-line {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.name-wrap {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 4px;
}
.gender-icon {
  flex: 0 0 auto;
  font-size: 15px;
}

.gender-icon.male {
  color: var(--color-info);
}
.gender-icon.female {
  color: var(--color-error);
}

.care-badge {
  flex: 0 0 auto;
  min-width: 22px;
  height: 22px;
  padding: 0 4px;
  border-radius: 4px;
  display: inline-grid;
  place-items: center;
  font-size: 13px;
  font-weight: 800;
  line-height: 1;
}
.patient-risk-row {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  padding-left: 2px;
}

.risk-chip {
  min-width: 20px;
  height: 20px;
  padding: 0 4px;
  border-radius: 3px;
  color: var(--color-on-primary);
  font-size: 12px;
  font-weight: 600;
  line-height: 1;
  display: inline-grid;
  place-items: center;
}
.bed {
  font-weight: 800;
  min-width: 2.2em;
  font-size: 16px;
  color: var(--color-text);
}

.name {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 15px;
  color: var(--color-text);
}
</style>
