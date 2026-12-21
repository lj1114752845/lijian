<script setup lang="ts">
import { NButton, NModal, NSpace, NTag } from 'naive-ui'
import type { QcCheckEvidenceForm, QcCheckPlan } from '../../api/check'
import CheckScoreEvidenceModal from '../CheckScoreEvidenceModal.vue'

type EvidencePickRow = {
  form: QcCheckEvidenceForm
  title: string
  hint: string
  filled: boolean
}

const evidencePickShow = defineModel<boolean>('evidencePickShow', { required: true })
const evidenceModalShow = defineModel<boolean>('evidenceModalShow', { required: true })
const startModal = defineModel<boolean>('startModal', { required: true })

defineProps<{
  evidencePickReadonly: boolean
  evidencePickRows: EvidencePickRow[]
  evidenceTargetForm: QcCheckEvidenceForm | null
  evidenceModalReadonly: boolean
  plan: QcCheckPlan | null
  starting: boolean
}>()

const emit = defineEmits<{
  pickEvidence: [form: QcCheckEvidenceForm]
  evidenceDone: [key: string, data: Record<string, unknown>]
  confirmStart: [notifyAssignee: boolean]
}>()
</script>

<template>
  <NModal
    v-model:show="evidencePickShow"
    preset="card"
    :title="evidencePickReadonly ? '选择要查看的证据' : '选择要交的证据'"
    style="width: 420px"
    :mask-closable="true"
    :z-index="2000"
  >
    <p class="evidence-pick-hint">
      本条目有多份证据，点选打开详情；选择窗会保留，便于连续切换。
    </p>
    <div class="evidence-pick-list">
      <button
        v-for="row in evidencePickRows"
        :key="row.form.key"
        type="button"
        class="evidence-pick-item"
        @click="emit('pickEvidence', row.form)"
      >
        <div class="evidence-pick-main">
          <span class="evidence-pick-title">{{ row.title }}</span>
          <span class="evidence-pick-sub">{{ row.hint }}</span>
        </div>
        <NTag size="small" :type="row.filled ? 'success' : 'warning'" :bordered="false">
          {{ row.filled ? '已交' : '未交' }}
        </NTag>
      </button>
    </div>
  </NModal>

  <CheckScoreEvidenceModal
    v-model:show="evidenceModalShow"
    :form="evidenceTargetForm"
    :ward-code="plan?.wardCode"
    :readonly="evidenceModalReadonly"
    @done="(key, data) => emit('evidenceDone', key, data)"
  />

  <NModal
    v-model:show="startModal"
    preset="card"
    title="开始检查"
    style="width: 480px"
    :mask-closable="false"
  >
    <p class="start-lead">
      开始「{{ plan?.title || '' }}」
      <template v-if="plan?.wardName || plan?.wardCode">
        （{{ plan?.wardName || plan?.wardCode }}）
      </template>
      。
    </p>
    <p v-if="plan?.assigneeName" class="start-wards">执行人：{{ plan.assigneeName }}</p>
    <p class="start-hint">默认不通知执行人（暗查/夜查可选用）。通知须点右侧按钮，避免误点。</p>
    <template #footer>
      <NSpace justify="end">
        <NButton :disabled="starting" @click="startModal = false">取消</NButton>
        <NButton type="primary" :loading="starting" @click="emit('confirmStart', false)">
          仅开始，不通知
        </NButton>
        <NButton :loading="starting" @click="emit('confirmStart', true)">开始并通知执行人</NButton>
      </NSpace>
    </template>
  </NModal>
</template>

<style scoped>
.evidence-pick-hint {
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--color-text-muted);
}

.evidence-pick-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.evidence-pick-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
  padding: 10px 12px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-surface);
  cursor: pointer;
  text-align: left;
}

.evidence-pick-item:hover {
  border-color: var(--color-primary);
  background: var(--mix-color-primary-6-color-surface);
}

.evidence-pick-main {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.evidence-pick-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text);
}

.evidence-pick-sub {
  font-size: 12px;
  color: var(--color-text-muted);
}

.start-lead {
  margin: 0 0 8px;
  font-size: 14px;
  line-height: 1.5;
}

.start-wards {
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--color-text-muted);
  line-height: 1.5;
}

.start-hint {
  margin: 0;
  font-size: 12px;
  color: var(--color-text-muted);
  line-height: 1.45;
}
</style>
