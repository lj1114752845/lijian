<script setup lang="ts">
import { NButton, NDataTable, NPagination, NScrollbar, NSpace, NTag, type DataTableColumns } from 'naive-ui'
import type { QcCheckPlan } from '../../api/check'
import { groupStatusSummary } from '../../views/qc/checkListColumns'
import type { PlanGroup } from '../../views/qc/planGroups'

defineProps<{
  loading: boolean
  planGroups: PlanGroup[]
  pagedPlanGroups: PlanGroup[]
  planColumns: DataTableColumns<QcCheckPlan>
  planTableMaxHeight: number
}>()

const planGroupPage = defineModel<number>('planGroupPage', { required: true })
const planGroupPageSize = defineModel<number>('planGroupPageSize', { required: true })

const emit = defineEmits<{
  startBatch: [g: PlanGroup]
}>()
</script>

<template>
  <div class="plan-pane" :class="{ 'is-loading': loading }">
    <NScrollbar class="plan-scroll">
      <div class="plan-groups">
        <div v-if="!loading && planGroups.length === 0" class="plan-empty">暂无检查计划</div>
        <div v-for="g in pagedPlanGroups" :key="g.key" class="plan-group">
          <div class="plan-group-head">
            <div class="plan-group-main">
              <div class="plan-group-title">{{ g.title }}</div>
              <div class="plan-group-meta">
                <span v-if="g.batchNo">组 {{ g.batchNo }}</span>
                <span>{{ g.plannedDate }}</span>
                <span>{{ g.checklistName || '—' }}</span>
                <span>{{ g.plans.length }} 个病区</span>
                <span>{{ groupStatusSummary(g.plans) }}</span>
                <NTag v-if="g.overdueCount > 0" size="small" type="error" :bordered="false">
                  逾期未开 {{ g.overdueCount }}
                </NTag>
              </div>
            </div>
            <NSpace size="small">
              <NButton
                v-if="g.plannedCount > 0"
                size="small"
                type="primary"
                @click="emit('startBatch', g)"
              >
                {{ g.plannedCount > 1 ? `整组开始（${g.plannedCount}）` : '开始' }}
              </NButton>
            </NSpace>
          </div>
          <NDataTable
            :columns="planColumns"
            :data="g.plans"
            :row-key="(r: QcCheckPlan) => r.id"
            :bordered="false"
            size="small"
            :max-height="g.plans.length > 8 ? planTableMaxHeight : undefined"
          />
        </div>
      </div>
    </NScrollbar>
    <div v-if="planGroups.length > 0" class="plan-pager">
      <NPagination
        v-model:page="planGroupPage"
        v-model:page-size="planGroupPageSize"
        :item-count="planGroups.length"
        :page-sizes="[10, 20, 50]"
        show-size-picker
        :prefix="({ itemCount }) => `共 ${itemCount ?? 0} 组`"
      />
    </div>
  </div>
</template>

<style scoped>
.plan-pane {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding-top: 8px;
}

.plan-pane.is-loading {
  opacity: 0.7;
}

.plan-scroll {
  flex: 1 1 auto;
  min-height: 0;
  height: 0;
}

.plan-scroll :deep(.n-scrollbar-container) {
  max-height: 100%;
}

.plan-groups {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding-right: 4px;
}

.plan-empty {
  padding: 32px 0;
  text-align: center;
  color: var(--color-text-muted);
  font-size: 13px;
}

.plan-group {
  flex-shrink: 0;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  overflow: hidden;
  background: var(--color-surface);
}

.plan-group-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 12px;
  border-bottom: 1px solid var(--color-border);
  background: var(--mix-color-text-4-color-surface);
}

.plan-group-title {
  font-size: 14px;
  font-weight: 650;
  line-height: 1.35;
}

.plan-group-meta {
  margin-top: 4px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px 12px;
  font-size: 12px;
  color: var(--color-text-muted);
}

.plan-group :deep(.n-data-table) {
  --n-th-padding: 8px 12px;
  --n-td-padding: 8px 12px;
}

.plan-pager {
  flex-shrink: 0;
  display: flex;
  justify-content: flex-end;
  padding: 8px 0 4px;
  background: var(--color-surface);
}
</style>
