<script setup lang="ts">
import { h } from 'vue'
import { NButton, NForm, NFormItem, NInput, NSelect, NTag } from 'naive-ui'
import { SCORE_RESULT_OPTIONS, type QcCheckPlan } from '../../api/check'
import type { ScoreDraft } from '../../composables/checkPlan/checkPlanDetailTypes'

defineProps<{
  plan: QcCheckPlan
  scores: ScoreDraft[]
  editing: boolean
  liveScore: { got: number; max: number; passRate: number | null }
  scoreLabel: (itemId: number) => {
    content: string
    maxScore: number
    required: boolean
    self: boolean
    itemRoleLabel?: string | null
  }
  hasScoreEvidence: (itemId: number) => boolean
  evidenceReady: (itemId: number, draft: ScoreDraft) => boolean
  evidenceFillLabel: (itemId: number, draft: ScoreDraft) => string
}>()

const summary = defineModel<string>('summary', { required: true })

const emit = defineEmits<{
  openEvidence: [itemId: number, opts: { readonly: boolean }]
}>()

function renderScoreOptionLabel(
  option: { label?: string; value?: string | number },
  itemId: string | number,
) {
  return h(
    'span',
    { 'data-test': `qc-score-option-${String(itemId)}-${String(option.value ?? '')}` },
    option.label ?? '',
  )
}
</script>

<template>
  <div class="section">
    <div class="score-head">
      <h2>执行打分</h2>
      <div class="score-meta">
        得分 {{ liveScore.got }} / {{ liveScore.max }}
        <template v-if="liveScore.passRate != null">
          · 合格率 {{ liveScore.passRate }}%
        </template>
        <NTag
          v-if="plan.record?.statusLabel"
          size="small"
          :type="plan.record.status === 'SUBMITTED' ? 'success' : 'info'"
          :bordered="false"
          style="margin-left: 8px"
        >
          {{ plan.record.statusLabel }}
        </NTag>
      </div>
    </div>

    <div class="score-list">
      <div v-for="draft in scores" :key="draft.itemId" class="score-row">
        <div class="score-content">
          <span v-if="scoreLabel(draft.itemId).required" class="req">*</span>
          {{ scoreLabel(draft.itemId).content }}
          <span class="max">（{{ scoreLabel(draft.itemId).maxScore }} 分）</span>
          <NTag
            v-if="scoreLabel(draft.itemId).itemRoleLabel"
            size="tiny"
            :type="scoreLabel(draft.itemId).self ? 'warning' : 'info'"
            :bordered="false"
            style="margin-left: 6px"
          >
            {{ scoreLabel(draft.itemId).itemRoleLabel }}
          </NTag>
        </div>
        <div class="score-evidence">
          <span v-if="!hasScoreEvidence(draft.itemId)" class="evidence-none">无需交证</span>
          <template v-else>
            <span class="req" title="须交齐证据">*</span>
            <NButton
              v-if="scoreLabel(draft.itemId).self"
              size="tiny"
              :type="evidenceReady(draft.itemId, draft) ? 'success' : 'warning'"
              :disabled="!evidenceReady(draft.itemId, draft)"
              secondary
              @click="emit('openEvidence', draft.itemId, { readonly: true })"
            >
              {{ evidenceReady(draft.itemId, draft) ? '查看证据' : '待病区交证' }}
            </NButton>
            <NButton
              v-else-if="editing && !evidenceReady(draft.itemId, draft)"
              size="tiny"
              type="primary"
              @click="emit('openEvidence', draft.itemId, { readonly: false })"
            >
              {{ evidenceFillLabel(draft.itemId, draft) }}
            </NButton>
            <NButton
              v-else-if="editing"
              size="tiny"
              type="success"
              secondary
              @click="emit('openEvidence', draft.itemId, { readonly: true })"
            >
              查看证据
            </NButton>
            <NButton
              v-else
              size="tiny"
              :type="evidenceReady(draft.itemId, draft) ? 'success' : 'default'"
              secondary
              :disabled="!evidenceReady(draft.itemId, draft)"
              @click="emit('openEvidence', draft.itemId, { readonly: true })"
            >
              {{ evidenceReady(draft.itemId, draft) ? '查看证据' : '证据待交' }}
            </NButton>
          </template>
        </div>
        <div class="score-result-field">
          <div v-if="scoreLabel(draft.itemId).required" class="score-field-label">
            <span class="req">*</span>打分
          </div>
          <div v-else class="score-field-label">打分</div>
          <NSelect
            v-model:value="draft.result"
            :options="SCORE_RESULT_OPTIONS"
            :disabled="
              !editing ||
              (scoreLabel(draft.itemId).self && !evidenceReady(draft.itemId, draft))
            "
            clearable
            :render-label="(option) => renderScoreOptionLabel(option, draft.itemId)"
            :data-test="`qc-score-select-${draft.itemId}`"
            :placeholder="
              scoreLabel(draft.itemId).self && !evidenceReady(draft.itemId, draft)
                ? '待病区交证'
                : '选择结果'
            "
            style="width: 120px"
          />
        </div>
        <div class="score-result-field" style="flex: 1; min-width: 120px">
          <div class="score-field-label">备注</div>
          <NInput v-model:value="draft.remark" :disabled="!editing" placeholder="可选" />
        </div>
      </div>
    </div>

    <NForm label-placement="top" style="margin-top: 16px">
      <NFormItem label="执行小结">
        <NInput
          v-model:value="summary"
          type="textarea"
          :rows="3"
          :disabled="!editing"
          maxlength="2000"
          placeholder="可选"
        />
      </NFormItem>
    </NForm>
  </div>
</template>

<style scoped>
.section {
  margin-top: 20px;
}

.score-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.score-head h2 {
  margin: 0;
  font-size: 16px;
}

.score-meta {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text-muted);
}

.score-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.score-row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 8px;
}

.score-content {
  flex: 1 1 220px;
  font-size: 13px;
  font-weight: 600;
  align-self: center;
}

.score-evidence {
  flex: 0 0 auto;
  min-width: 108px;
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 4px;
  align-self: center;
}

.score-result-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.score-field-label {
  font-size: 12px;
  color: var(--color-text-muted);
  line-height: 1.2;
}

.evidence-none {
  font-size: 12px;
  color: var(--color-text-muted);
}

.req {
  color: var(--color-error);
  margin-right: 2px;
}

.max {
  color: var(--color-text-muted);
  font-weight: 500;
}

</style>
