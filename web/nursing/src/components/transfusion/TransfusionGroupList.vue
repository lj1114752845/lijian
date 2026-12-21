<script setup lang="ts">
import { NButton } from 'naive-ui'
import type { BloodBagItem } from '../../api/transfusion'
import {
  actionLabel,
  bagStatusText,
  bagTimeText,
  caseStatusText,
  caseTimeText,
  groupPatientLabel,
  pendingCount,
  type BagGroup,
} from '../../utils/transfusionLabels'

const props = defineProps<{
  groups: BagGroup[]
  collapsed: Set<string>
}>()

const emit = defineEmits<{
  toggle: [id: string]
  detail: [bag: BloodBagItem]
}>()

function isCollapsed(id: string): boolean {
  return props.collapsed.has(id)
}
</script>

<template>
  <div class="sheet">
    <article v-for="group in props.groups" :key="group.transfusionId" class="group">
      <header class="group-head" @click="emit('toggle', group.transfusionId)">
        <div class="main">
          <div class="head">
            <span class="cat">输血</span>
            <span class="title">{{ groupPatientLabel(group) }}</span>
            <span class="status-chip">{{ caseStatusText(group.caseStatus) }}</span>
            <span class="bag-count">{{ group.bags.length }} 袋</span>
            <span v-if="pendingCount(group)" class="next-chip">
              {{ pendingCount(group) }} 袋待执行
            </span>
          </div>
          <div class="meta">
            {{
              [
                group.requestNo ? `申请 ${group.requestNo}` : '',
                group.productSummary,
                group.totalVolume ? `总量 ${group.totalVolume}` : '',
                group.transfusionNo ? `病例 ${group.transfusionNo}` : '',
              ]
                .filter((x) => (x ?? '').toString().trim())
                .join(' · ')
            }}
          </div>
          <div class="meta">{{ caseTimeText(group) }}</div>
        </div>
        <div class="group-act">
          <span class="muted">{{ isCollapsed(group.transfusionId) ? '展开' : '收起' }}</span>
        </div>
      </header>

      <div v-if="!isCollapsed(group.transfusionId)" class="group-bags">
        <div v-for="bag in group.bags" :key="bag.id" class="group-bag" @click="emit('detail', bag)">
          <div class="bag-main">
            <div class="head">
              <span class="bag-no">{{ bag.bagNo }}</span>
              <span class="status-chip">{{ bagStatusText(bag) }}</span>
              <span v-if="bag.nextAction" class="next-chip">{{ actionLabel(bag) }}</span>
            </div>
            <div class="meta">
              {{
                [bag.productName, bag.abo ? `${bag.abo}${bag.rh ?? ''}` : '', bag.volumeText, bag.crossmatchResult]
                  .filter((x) => (x ?? '').toString().trim())
                  .join(' · ')
              }}
            </div>
            <div class="meta">{{ bagTimeText(bag) }}</div>
          </div>
          <div class="act">
            <span v-if="bag.nextAction" class="muted">执行请至 PDA</span>
            <NButton size="tiny" quaternary @click.stop="emit('detail', bag)">详情</NButton>
          </div>
        </div>
      </div>
    </article>
  </div>
</template>

<style scoped>
.sheet {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 10px 12px 16px;
}
.group {
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: var(--color-surface);
  overflow: hidden;
}
.group-head {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 10px;
  align-items: center;
  padding: 10px 12px;
  background: var(--color-surface);
  cursor: pointer;
}
.group-head:hover { background: var(--mix-color-primary-14-color-surface); }
.group-act { display: flex; align-items: center; gap: 8px; }
.bag-count {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: 999px;
  font-size: 12px;
  color: var(--color-text-secondary);
  background: rgba(var(--color-text-rgb), 0.04);
  flex: none;
}
.group-bags {
  display: flex;
  flex-direction: column;
  border-top: 1px solid var(--color-border);
}
.group-bag {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 110px;
  gap: 10px;
  align-items: center;
  padding: 8px 12px 8px 20px;
  border-top: 1px dashed var(--color-border);
  cursor: pointer;
}
.group-bag:first-child { border-top: none; }
.group-bag:hover { background: var(--mix-color-primary-14-color-surface); }
.bag-main { min-width: 0; }
.bag-no { font-size: 13px; font-weight: 600; }
.group-bag .head { flex-wrap: wrap; }
.main { min-width: 0; }
.head {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.cat {
  flex: none;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-primary);
}
.title {
  font-size: 14px;
  font-weight: 600;
  overflow-wrap: anywhere;
  min-width: 0;
}
.meta {
  margin-top: 2px;
  font-size: 12px;
  color: var(--color-text-muted);
}
.status-chip {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
  color: var(--color-primary);
  background: var(--mix-color-primary-14-color-surface);
  box-shadow: inset 0 0 0 1px var(--mix-color-primary-36-color-border);
  flex: none;
}
.next-chip {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
  color: var(--color-warning-text);
  background: rgba(var(--color-warning-rgb), 0.14);
  box-shadow: inset 0 0 0 1px rgba(var(--color-warning-rgb), 0.4);
  flex: none;
}
.act {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 4px;
  text-align: right;
  font-size: 12px;
}
.muted { color: var(--color-text-muted); }
</style>
