<script setup lang="ts">
/**
 * 交班草稿填写区：班次头操作 + 选中病人字段编辑。
 */
import { NButton, NFormItem, NInput, NScrollbar, NTag } from 'naive-ui'
import {
  nurseLevelLabel,
  shiftStatusLabel,
  shiftStatusType,
  type HandPatient,
  type HandShiftDetail,
  type HandShiftSummary,
} from '../../types/handover'
import {
  fieldIsText,
  fieldRows,
  fieldValue,
  modelFieldsOf,
  setFieldValue,
} from './patientModel'
import { formatDateTime } from '../../utils/format'

defineProps<{
  detail: HandShiftDetail
  selectedPatient: HandPatient | null
  editable: boolean
  loading: boolean
  shiftDisplayName: (s: HandShiftSummary) => string
}>()

const emit = defineEmits<{
  (e: 'open-summary'): void
  (e: 'submit'): void
  (e: 'accept'): void
  (e: 'save-confirmed'): void
  (e: 'cancel'): void
}>()

/** 床卡风险标快照是 tag_name 逗号拼接 */
function riskTagList(raw: string): string[] {
  return (raw || '')
    .split(/[,，、]/)
    .map((s) => s.trim())
    .filter(Boolean)
}
</script>

<template>
  <section class="detail-pane">
    <div class="detail-head">
      <div>
        <h3>
          {{ detail.shift.wardName }} ·
          {{ shiftDisplayName(detail.shift) }}
          <NTag size="small" :type="shiftStatusType(detail.shift.status)" class="ml">
            {{ shiftStatusLabel[detail.shift.status] ?? detail.shift.status }}
          </NTag>
        </h3>
        <span class="sub">{{ detail.shift.shiftDate }}</span>
      </div>
      <div class="actions-space">
        <NButton secondary @click="emit('open-summary')">病区综述</NButton>
        <NButton
          v-if="detail.shift.status === 'DRAFT'"
          type="primary"
          @click="emit('submit')"
        >
          确认交班
        </NButton>
        <NButton
          v-if="detail.shift.status === 'SUBMITTED'"
          type="primary"
          @click="emit('accept')"
        >
          确认接班
        </NButton>
        <NButton
          v-if="detail.shift.status === 'ACCEPTED' && editable"
          :loading="loading"
          @click="emit('save-confirmed')"
        >
          保存修改
        </NButton>
        <NButton
          v-if="detail.shift.status === 'DRAFT' || detail.shift.status === 'SUBMITTED'"
          secondary
          @click="emit('cancel')"
        >
          作废
        </NButton>
      </div>
    </div>

    <div v-if="selectedPatient" class="patient-editor">
      <NScrollbar class="patient-editor-scroll">
        <div class="pane-title">
          {{ selectedPatient.bedNo }} {{ selectedPatient.patientName }}
          · {{ selectedPatient.ageText }}
          · {{ nurseLevelLabel(selectedPatient.nurseLevel) }}
          <template v-if="riskTagList(selectedPatient.riskTags).length">
            · 风险 {{ riskTagList(selectedPatient.riskTags).join('、') }}
          </template>
          · {{ selectedPatient.diagnosis || '无诊断' }}
        </div>
        <NFormItem
          v-for="field in modelFieldsOf(selectedPatient)"
          :key="field.code"
          :label="field.required ? `${field.label} *` : field.label"
          label-placement="top"
        >
          <NInput
            :value="fieldValue(selectedPatient, field.code)"
            :type="fieldIsText(field.code) ? 'text' : 'textarea'"
            :rows="fieldRows(field.code)"
            :disabled="!editable"
            @update:value="(v) => selectedPatient && setFieldValue(selectedPatient, field.code, v)"
          />
        </NFormItem>
        <div class="save-row">
          <span v-if="selectedPatient.updateTime" class="save-meta">
            上次保存 {{ formatDateTime(selectedPatient.updateTime) }}
            <template v-if="selectedPatient.updateName"> · {{ selectedPatient.updateName }}</template>
          </span>
          <span v-else class="save-meta muted">尚未保存</span>
        </div>
      </NScrollbar>
    </div>
  </section>
</template>

<style scoped>
.detail-pane {
  background: var(--color-surface);
  border-radius: 12px;
  padding: 14px;
  box-shadow: 0 8px 20px var(--card-shadow);
  min-height: 0;
  color: var(--color-text);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.detail-head {
  flex-shrink: 0;
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: flex-start;
  margin-bottom: 14px;
}

.detail-head h3 {
  margin: 0 0 6px;
  font-size: 20px;
  color: var(--color-text);
  font-weight: 700;
}

.sub {
  display: block;
  font-size: 14px;
  color: var(--color-text-secondary);
  line-height: 1.45;
}

.ml {
  margin-left: 8px;
  vertical-align: middle;
}

.actions-space {
  display: flex;
  align-items: center;
  gap: 8px 12px;
}

.pane-title {
  font-weight: 700;
  font-size: 16px;
  color: var(--color-text);
  margin-bottom: 12px;
}

.patient-editor {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  color: var(--color-text);
}

.patient-editor-scroll {
  flex: 1;
  min-height: 0;
}

.patient-editor :deep(.n-form-item-label) {
  font-size: 15px;
  color: var(--color-text);
}

.save-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 8px;
  flex-wrap: wrap;
}

.save-meta {
  font-size: 12px;
  color: var(--color-text-secondary);
}

.save-meta.muted {
  color: var(--color-text-muted);
}
</style>
