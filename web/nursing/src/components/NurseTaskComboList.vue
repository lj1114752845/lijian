<script setup lang="ts">
import { computed } from 'vue'
import { NButton, NEmpty } from 'naive-ui'
import type { NurseTaskItem } from '../api/nurseTasks'
import { formatDateTime, formatPatientLabel } from '../utils/format'
import {
  canCompleteNurseTask,
  nurseTaskChip,
  type NurseTaskStatusTone,
} from '../utils/nurseTaskStatus'
import { nurseTaskTypeLabel } from '../utils/nurseTaskType'
import { nurseTaskContentNote, nurseTaskDisplayTitle, nurseTaskSurgeryNote } from '../utils/nurseTaskDisplay'
import { hasCareEvidenceFilled, isCareEvidenceTask } from '../utils/careEvidenceTask'
import { isSheetFillTask } from '../utils/sheetExternalParams'
import { qcRiskOriginBadge } from '../utils/qcRiskOrigin'

const props = withDefaults(
  defineProps<{
    rows: NurseTaskItem[]
    completingId?: string | null
    /** 病区列表显示病人列 */
    showPatient?: boolean
    /** 「全部」时标出待办/已完成/已取消 */
    showPlainStatus?: boolean
  }>(),
  {
    completingId: null,
    showPatient: false,
    showPlainStatus: false,
  },
)

const emit = defineEmits<{
  complete: [row: NurseTaskItem]
  fill: [row: NurseTaskItem]
  'view-evidence': [row: NurseTaskItem]
}>()

function statusChip(row: NurseTaskItem) {
  return nurseTaskChip(row, props.showPlainStatus)
}

/** 每行角标预算一次（逾期/超时完成要看时间字段），模板只查表。 */
const statusChips = computed(() => {
  const map = new Map<string, { text: string; tone: NurseTaskStatusTone }>()
  for (const row of props.rows) {
    const chip = statusChip(row)
    if (chip) map.set(row.id, chip)
  }
  return map
})

function patientLabel(row: NurseTaskItem) {
  return formatPatientLabel(row.bedNo, row.patientName, row.cureNo) || '—'
}

function taskKindLabel(row: NurseTaskItem) {
  return nurseTaskTypeLabel(row.taskType, row.title)
}

function actionLabel(row: NurseTaskItem) {
  if (isSheetFillTask(row) || isCareEvidenceTask(row)) return '填写'
  return '执行'
}

function onAct(row: NurseTaskItem) {
  if (isSheetFillTask(row)) {
    emit('fill', row)
  } else {
    emit('complete', row)
  }
}

/** PC：文书 / 护理交证可点；其余临床执行请至 PDA。 */
function showExecButton(row: NurseTaskItem) {
  return isSheetFillTask(row) || isCareEvidenceTask(row)
}

function pendingHint(_row: NurseTaskItem) {
  return '执行请至 PDA'
}

function canViewEvidence(row: NurseTaskItem) {
  if (canCompleteNurseTask(row.status)) return false
  return isCareEvidenceTask(row) && hasCareEvidenceFilled(row)
}
</script>

<template>
  <div v-if="!rows.length" class="empty">
    <NEmpty description="暂无任务" />
  </div>
  <div v-else class="sheet">
    <article v-for="row in rows" :key="row.id" class="combo plain">
      <div class="plain-row">
        <div class="plain-main">
          <div class="item-head">
            <span class="item-name">{{ nurseTaskDisplayTitle(row) }}</span>
            <span
              v-if="qcRiskOriginBadge(row)"
              class="origin-chip"
            >{{ qcRiskOriginBadge(row) }}</span>
            <span
              v-if="statusChips.get(row.id)"
              class="status-chip"
              :data-tone="statusChips.get(row.id)?.tone"
            >{{ statusChips.get(row.id)?.text }}</span>
          </div>
          <div class="muted">
            <span v-if="showPatient">{{ patientLabel(row) }} · </span>
            {{ taskKindLabel(row) }}
            ·
            {{ row.planTime ? formatDateTime(row.planTime) : '—' }}
            <template v-if="nurseTaskSurgeryNote(row)"> · {{ nurseTaskSurgeryNote(row) }}</template>
            <template v-if="nurseTaskContentNote(row)"> · {{ nurseTaskContentNote(row) }}</template>
          </div>
        </div>
        <div class="line-act">
          <template v-if="canCompleteNurseTask(row.status)">
            <NButton
              v-if="showExecButton(row)"
              size="small"
              type="primary"
              :loading="completingId === row.id"
              :disabled="completingId != null && completingId !== row.id"
              @click="onAct(row)"
            >
              {{ actionLabel(row) }}
            </NButton>
            <span v-else class="muted">{{ pendingHint(row) }}</span>
          </template>
          <NButton
            v-else-if="canViewEvidence(row)"
            size="small"
            quaternary
            @click="emit('view-evidence', row)"
          >
            查看证据
          </NButton>
          <span v-else class="muted">—</span>
        </div>
      </div>
    </article>
  </div>
</template>

<style scoped>
.empty {
  padding: 48px 16px;
}
.sheet {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 10px 12px 16px;
}
.combo {
  border: 1px solid var(--color-border);
  border-radius: 8px;
  padding: 8px 10px 6px;
  background: var(--color-surface);
}
.muted {
  color: var(--color-text-muted);
  font-size: 12px;
}
.origin-chip {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: 999px;
  font-size: 12px;
  line-height: 1;
  font-weight: 500;
  white-space: nowrap;
  flex: none;
  color: var(--age-color);
  background: var(--mix-age-color-14-color-surface);
  box-shadow: inset 0 0 0 1px var(--mix-age-color-42-color-border);
}
.status-chip {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: 999px;
  font-size: 12px;
  line-height: 1;
  font-weight: 500;
  white-space: nowrap;
  flex: none;
  color: var(--color-text-muted);
  background: var(--mix-color-text-muted-10-color-surface);
  box-shadow: inset 0 0 0 1px var(--color-border);
}
.status-chip[data-tone='pending'] {
  color: var(--color-primary);
  background: var(--mix-color-primary-14-color-surface);
  box-shadow: inset 0 0 0 1px var(--mix-color-primary-36-color-border);
}
.status-chip[data-tone='done'] {
  color: var(--color-text-secondary);
  background: var(--mix-color-text-secondary-10-color-surface);
  box-shadow: inset 0 0 0 1px var(--color-border);
}
.status-chip[data-tone='warn'] {
  color: var(--age-color);
  background: var(--mix-age-color-14-color-surface);
  box-shadow: inset 0 0 0 1px var(--mix-age-color-42-color-border);
}
.item-head {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.item-name {
  font-size: 14px;
  font-weight: 600;
  overflow-wrap: anywhere;
  min-width: 0;
}
.plain-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 88px;
  gap: 10px;
  align-items: center;
}
.plain-main {
  min-width: 0;
}
.line-act {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  min-height: 28px;
}
</style>
