<script setup lang="ts">
import { watch } from 'vue'
import { NButton, NCard, useMessage } from 'naive-ui'
import AdverseDetailActionsSection from '../components/adverse/AdverseDetailActionsSection.vue'
import AdverseDetailRcaSection from '../components/adverse/AdverseDetailRcaSection.vue'
import AdverseDetailSourceModals from '../components/adverse/AdverseDetailSourceModals.vue'
import AdverseDetailSummary from '../components/adverse/AdverseDetailSummary.vue'
import { useAdverseDetail } from '../composables/useAdverseDetail'

const message = useMessage()
const {
  router,
  uiNotice,
  loading,
  saving,
  row,
  returnShow,
  returnComment,
  sourceShow,
  sourceLoading,
  source,
  sourceFormConfig,
  sourceFormDocument,
  sourceFormRecord,
  sourceFormKey,
  sourceFormError,
  sourceTitle,
  sourcePatientId,
  sourceVisitId,
  sourceExternalParams,
  sourceUseCe,
  sourceHost,
  rcaForm,
  fishboneCategories,
  causePresets,
  actionForm,
  pendingName,
  pendingParts,
  pendingSubs,
  evidenceShow,
  evidenceTitle,
  evidenceConfig,
  evidenceRecord,
  evidenceKey,
  actionPresetOptions,
  userOptions,
  canHandle,
  steps,
  stepIndex,
  TEMP_PART_OPTIONS,
  showActionMenu,
  openSource,
  formatTime,
  patientLabel,
  orgLabel,
  statusType,
  onStartAnalysis,
  onReturn,
  confirmReturn,
  onSaveRca,
  fillRootCauseFromFishbone,
  emptyFishbone,
  actionSubLines,
  pushPendingSub,
  removePendingSub,
  onAddAction,
  openSubLine,
  followupType,
  isWeakResult,
  hasOpenAction,
  canCloseAdverse,
  onFollowup,
  onDeleteAction,
  onClose,
  canEditSubs,
  canFollow,
} = useAdverseDetail()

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
      <AdverseDetailSummary
        v-if="row"
        :row="row"
        :steps="steps"
        :step-index="stepIndex"
        :format-time="formatTime"
        :patient-label="patientLabel"
        :org-label="orgLabel"
        :status-type="statusType"
        @back="router.push('/adverse')"
        @open-source="openSource"
      />
      <NButton v-else text type="primary" @click="router.push('/adverse')">← 返回列表</NButton>

      <template v-if="row">
        <AdverseDetailRcaSection
          :row="row"
          :can-handle="canHandle"
          :saving="saving"
          :rca-form="rcaForm"
          :fishbone-categories="fishboneCategories"
          :cause-presets="causePresets"
          :empty-fishbone="emptyFishbone"
          :format-time="formatTime"
          @save-rca="onSaveRca"
          @fill-root-cause="fillRootCauseFromFishbone"
          @return="onReturn"
        />

        <AdverseDetailActionsSection
          v-model:pending-name="pendingName"
          v-model:pending-parts="pendingParts"
          v-model:pending-subs="pendingSubs"
          :row="row"
          :can-handle="canHandle"
          :saving="saving"
          :can-close-adverse="canCloseAdverse"
          :action-form="actionForm"
          :action-preset-options="actionPresetOptions"
          :user-options="userOptions"
          :temp-part-options="TEMP_PART_OPTIONS"
          :show-action-menu="showActionMenu"
          :action-sub-lines="actionSubLines"
          :has-open-action="hasOpenAction"
          :followup-type="followupType"
          :is-weak-result="isWeakResult"
          :can-edit-subs="canEditSubs"
          :can-follow="canFollow"
          @push-pending-sub="pushPendingSub"
          @remove-pending-sub="removePendingSub"
          @add-action="onAddAction"
          @open-sub-line="(action, line) => openSubLine(action, line)"
          @followup="onFollowup"
          @delete-action="onDeleteAction"
          @start-analysis="onStartAnalysis"
          @return="onReturn"
          @close="onClose"
        />
      </template>
    </NCard>

    <AdverseDetailSourceModals
      v-model:return-show="returnShow"
      v-model:return-comment="returnComment"
      v-model:source-show="sourceShow"
      v-model:evidence-show="evidenceShow"
      :saving="saving"
      :source-loading="sourceLoading"
      :source="source"
      :source-form-config="sourceFormConfig"
      :source-form-document="sourceFormDocument"
      :source-form-record="sourceFormRecord"
      :source-form-key="sourceFormKey"
      :source-form-error="sourceFormError"
      :source-title="sourceTitle"
      :source-patient-id="sourcePatientId"
      :source-visit-id="sourceVisitId"
      :source-external-params="sourceExternalParams"
      :source-use-ce="sourceUseCe"
      :source-host="sourceHost"
      :evidence-title="evidenceTitle"
      :evidence-config="evidenceConfig"
      :evidence-record="evidenceRecord"
      :evidence-key="evidenceKey"
      :confirm-return="confirmReturn"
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
</style>
