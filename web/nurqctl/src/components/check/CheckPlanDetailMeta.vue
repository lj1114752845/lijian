<script setup lang="ts">
import { NButton, NDescriptions, NDescriptionsItem, NSpace, NTag } from 'naive-ui'
import type { QcCheckPlan } from '../../api/check'
import { isOverdueUnstarted } from '../../utils/checkPlanSchedule'
import type { checkPlanStatusType } from '../../utils/checkStatusTag'

defineProps<{
  plan: QcCheckPlan
  statusType: typeof checkPlanStatusType
  saving: boolean
}>()

const emit = defineEmits<{
  back: []
  start: []
  cancel: []
}>()
</script>

<template>
  <div class="head">
    <NButton text type="primary" @click="emit('back')">← 返回列表</NButton>
    <div class="title-row">
      <h1>{{ plan.title }}</h1>
      <NTag size="small" :type="statusType(plan.status)" :bordered="false">
        {{ plan.statusLabel }}
      </NTag>
      <NTag
        v-if="isOverdueUnstarted(plan.status, plan.plannedDate)"
        size="small"
        type="error"
        :bordered="false"
      >
        逾期未开
      </NTag>
    </div>
    <div class="sub">
      {{ plan.planNo }} · {{ plan.checklistName || '检查表' }} · 计划检查日
      {{ plan.plannedDate }}
    </div>
  </div>

  <NDescriptions label-placement="left" :column="2" bordered size="small" class="meta">
    <NDescriptionsItem label="检查组">
      {{ plan.batchNo || '—' }}
    </NDescriptionsItem>
    <NDescriptionsItem label="病区">
      {{ plan.wardName || plan.wardCode || '—' }}
    </NDescriptionsItem>
    <NDescriptionsItem label="执行人">
      <template v-if="plan.assigneeName">
        {{ plan.assigneeName }}
      </template>
      <template v-else>—</template>
    </NDescriptionsItem>
    <NDescriptionsItem label="检查表">
      {{ plan.checklistName }}（{{ plan.checklistCode }}）
    </NDescriptionsItem>
    <template v-if="plan.record?.status === 'SUBMITTED'">
      <NDescriptionsItem label="检查人">
        {{ plan.record.checkerName || '—' }}
      </NDescriptionsItem>
      <NDescriptionsItem label="完成时间">
        {{ plan.record.checkedAt || '—' }}
      </NDescriptionsItem>
    </template>
    <NDescriptionsItem label="备注" :span="2">{{ plan.remark || '—' }}</NDescriptionsItem>
  </NDescriptions>

  <div v-if="plan.status === 'PLANNED'" class="section actions">
    <NSpace justify="end">
      <NButton type="primary" :loading="saving" @click="emit('start')">开始检查</NButton>
      <NButton type="warning" @click="emit('cancel')">取消计划</NButton>
    </NSpace>
  </div>
</template>

<style scoped>
.head {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.title-row h1 {
  margin: 0;
  font-size: 20px;
  font-weight: 800;
}

.sub {
  color: var(--color-text-muted);
  font-size: 13px;
  font-weight: 600;
}

.meta {
  margin-top: 12px;
}

.section {
  margin-top: 20px;
}

.actions {
  display: flex;
  justify-content: flex-end;
}
</style>
