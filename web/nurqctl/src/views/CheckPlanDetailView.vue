<script setup lang="ts">
import { watch } from 'vue'
import { NButton, NCard, NSpace, useMessage } from 'naive-ui'
import CheckPlanDetailMeta from '../components/check/CheckPlanDetailMeta.vue'
import CheckPlanDetailModals from '../components/check/CheckPlanDetailModals.vue'
import CheckPlanIssuesPanel from '../components/check/CheckPlanIssuesPanel.vue'
import CheckPlanScorePanel from '../components/check/CheckPlanScorePanel.vue'
import { useCheckPlanDetail } from '../composables/useCheckPlanDetail'

const message = useMessage()
const {
  router,
  uiNotice,
  loading,
  saving,
  plan,
  userOptions,
  summary,
  scores,
  issues,
  defaultOwnerEmpNo,
  editing,
  improving,
  canClose,
  startModal,
  starting,
  evidenceModalShow,
  evidenceModalReadonly,
  evidenceTarget,
  evidencePickShow,
  evidencePickReadonly,
  evidencePickRows,
  itemOptions,
  liveScore,
  statusType,
  issueDraftEditable,
  issueAssignEditable,
  issueServerRow,
  openStart,
  confirmStart,
  onSave,
  onSubmit,
  onCancel,
  onClose,
  openScoreEvidence,
  onPickEvidenceFormClick,
  onScoreEvidenceDone,
  openIssueEvidenceForm,
  hasScoreEvidence,
  evidenceReady,
  evidenceFillLabel,
  scoreLabel,
  addIssue,
  removeIssue,
  persistNewIssue,
  onAssign,
  canFollowIssue,
  followupType,
  onFollowup,
  issueEvidenceDisplayLines,
  pushIssueSub,
  removeIssueSub,
} = useCheckPlanDetail()

watch(
  () => uiNotice.notice.value,
  (n) => {
    if (n) message[n.type](n.text)
  },
)
</script>

<template>
  <div class="page">
    <NCard :bordered="false" class="card" :loading="loading">
      <CheckPlanDetailMeta
        v-if="plan"
        :plan="plan"
        :status-type="statusType"
        :saving="saving"
        @back="router.push('/check')"
        @start="openStart"
        @cancel="onCancel"
      />
      <NButton v-else text type="primary" @click="router.push('/check')">← 返回列表</NButton>

      <template v-if="plan?.record">
        <CheckPlanScorePanel
          v-model:summary="summary"
          :plan="plan"
          :scores="scores"
          :editing="editing"
          :live-score="liveScore"
          :score-label="scoreLabel"
          :has-score-evidence="hasScoreEvidence"
          :evidence-ready="evidenceReady"
          :evidence-fill-label="evidenceFillLabel"
          @open-evidence="(id, opts) => openScoreEvidence(id, opts)"
        />

        <CheckPlanIssuesPanel
          :issues="issues"
          :editing="editing"
          :improving="improving"
          :saving="saving"
          :default-owner-emp-no="defaultOwnerEmpNo"
          :assignee-name="plan.assigneeName"
          :item-options="itemOptions"
          :user-options="userOptions"
          :issue-draft-editable="issueDraftEditable"
          :issue-assign-editable="issueAssignEditable"
          :issue-server-row="issueServerRow"
          :can-follow-issue="canFollowIssue"
          :followup-type="followupType"
          :issue-evidence-display-lines="issueEvidenceDisplayLines"
          @add-issue="addIssue"
          @remove-issue="removeIssue"
          @persist-new-issue="persistNewIssue"
          @assign="onAssign"
          @followup="onFollowup"
          @push-sub="pushIssueSub"
          @remove-sub="removeIssueSub"
          @open-evidence-form="openIssueEvidenceForm"
        />

          <div v-if="editing" class="actions">
            <NSpace justify="end">
              <NButton :loading="saving" @click="onSave">保存草稿</NButton>
              <NButton type="primary" :loading="saving" @click="onSubmit">提交完成</NButton>
              <NButton type="warning" @click="onCancel">取消计划</NButton>
            </NSpace>
          </div>

          <div v-if="improving" class="actions">
            <NSpace justify="end" align="center">
              <span v-if="!canClose" class="hint">有待整改问题时，须全部完成并评为有效后方可完成检查</span>
            <span v-else-if="!(plan.record?.issues?.length)" class="hint">无整改问题，可直接完成检查</span>
              <NButton type="primary" :disabled="!canClose" :loading="saving" @click="onClose">
                完成检查
              </NButton>
            </NSpace>
        </div>
      </template>
    </NCard>

    <CheckPlanDetailModals
      v-model:evidence-pick-show="evidencePickShow"
      v-model:evidence-modal-show="evidenceModalShow"
      v-model:start-modal="startModal"
      :evidence-pick-readonly="evidencePickReadonly"
      :evidence-pick-rows="evidencePickRows"
      :evidence-target-form="evidenceTarget?.form ?? null"
      :evidence-modal-readonly="evidenceModalReadonly"
      :plan="plan"
      :starting="starting"
      @pick-evidence="onPickEvidenceFormClick"
      @evidence-done="onScoreEvidenceDone"
      @confirm-start="confirmStart"
    />
  </div>
</template>

<style scoped>
.page {
  width: 100%;
}

.card {
  border-radius: 12px;
  box-shadow: 0 8px 20px var(--card-shadow);
}

.actions {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}

.hint {
  font-size: 12px;
  color: var(--color-text-muted);
}
</style>
