<script setup lang="ts">
import { NButton, NDescriptions, NDescriptionsItem, NSpace, NTag } from 'naive-ui'
import type { AdverseEvent } from '../../api/adverse'

defineProps<{
  row: AdverseEvent
  steps: Array<{ key: string; label: string }>
  stepIndex: number
  formatTime: (v: string | null | undefined) => string
  patientLabel: (r: AdverseEvent) => string
  orgLabel: (r: AdverseEvent) => string
  statusType: (status: string) => 'default' | 'info' | 'success' | 'warning' | 'error'
}>()

const emit = defineEmits<{
  back: []
  openSource: []
}>()
</script>

<template>
  <div class="head">
    <NButton text type="primary" @click="emit('back')">← 返回列表</NButton>
    <div class="title-row">
      <h1>{{ row.title }}</h1>
      <NTag size="small" :type="statusType(row.status)" :bordered="false">
        {{ row.statusLabel }}
      </NTag>
      <NTag
        size="small"
        :type="row.occurrenceKind === 'HAZARD' ? 'warning' : 'info'"
        :bordered="false"
      >
        {{ row.occurrenceKindLabel }}
      </NTag>
    </div>
    <div class="sub">
      {{ row.eventNo }} · {{ row.eventTypeLabel }} · {{ row.severityLabel }}
    </div>
    <div v-if="stepIndex >= 0" class="steps">
      <span
        v-for="(s, i) in steps"
        :key="s.key"
        class="step"
        :class="{ done: i <= stepIndex, current: i === stepIndex }"
      >
        {{ s.label }}
      </span>
    </div>
  </div>

  <NSpace style="margin-bottom: 8px">
    <NButton size="small" :disabled="!row.sourceRecordId" @click="emit('openSource')">
      查看源文书
    </NButton>
    <span v-if="!row.sourceRecordId" class="fishbone-hint">无关联发生报告</span>
  </NSpace>
  <NDescriptions label-placement="left" :column="2" bordered size="small">
    <NDescriptionsItem label="发生时间">{{ formatTime(row.occurredAt) }}</NDescriptionsItem>
    <NDescriptionsItem label="上报人">
      {{ row.reporterName }}（{{ row.reporterEmpNo }}）
    </NDescriptionsItem>
    <NDescriptionsItem label="患者">{{ patientLabel(row) }}</NDescriptionsItem>
    <NDescriptionsItem label="床号">{{ row.bedNo || '—' }}</NDescriptionsItem>
    <NDescriptionsItem label="诊疗号">{{ row.cureNo || '—' }}</NDescriptionsItem>
    <NDescriptionsItem label="病区/科室">{{ orgLabel(row) }}</NDescriptionsItem>
    <NDescriptionsItem label="处理人">
      <template v-if="row.reviewerName">
        {{ row.reviewerName }}（{{ row.reviewerEmpNo }}）
      </template>
      <template v-else>—</template>
    </NDescriptionsItem>
    <NDescriptionsItem label="提交/结案">
      {{ formatTime(row.submittedAt) }} / {{ formatTime(row.closedAt) }}
    </NDescriptionsItem>
    <NDescriptionsItem label="经过描述" :span="2">
      <div class="text-block">{{ row.description }}</div>
    </NDescriptionsItem>
    <NDescriptionsItem label="即时处置" :span="2">
      <div class="text-block">{{ row.immediateAction || '—' }}</div>
    </NDescriptionsItem>
    <NDescriptionsItem label="审核意见" :span="2">
      <div class="text-block">{{ row.reviewComment || '—' }}</div>
    </NDescriptionsItem>
  </NDescriptions>
</template>

<style scoped>
.fishbone-hint {
  margin: 0 0 10px;
  font-size: 12px;
  color: var(--color-text-muted);
}

.head {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-bottom: 12px;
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

.steps {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 4px;
}

.step {
  font-size: 12px;
  padding: 2px 8px;
  border-radius: 999px;
  color: var(--color-text-muted);
  background: rgba(var(--color-text-rgb), 0.06);
}

.step.done {
  color: var(--color-primary);
  background: rgba(var(--color-primary-rgb), 0.14);
}

.step.current {
  font-weight: 700;
  box-shadow: 0 0 0 1px var(--color-primary);
}

.text-block {
  white-space: pre-wrap;
  line-height: 1.6;
}
</style>
