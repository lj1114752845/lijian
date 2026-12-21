<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  NButton,
  NDescriptions,
  NDescriptionsItem,
  NEmpty,
  NModal,
  NScrollbar,
  NSpin,
  NTag,
  useMessage,
} from 'naive-ui'
import type { RecordData, SheetConfigData } from '@sheet/core'
import { SheetForm } from '@sheet/dom-gui'
import '@sheet/dom-gui/style.css'
import type {
  CheckEvidenceForm,
  QcCheckPlan,
  QcCheckPlanIssue,
  QcCheckPlanScore,
} from '../api/checkPlans'
import { formatDateTime } from '../utils/format'
import { parseEvidenceConfig, parseEvidenceRecord } from '../utils/evidenceForms'
import { qcIssueStatusType } from '../utils/qcWorkStatus'
import NurseLoading from './NurseLoading.vue'

const props = defineProps<{
  show: boolean
  loading?: boolean
  detail: QcCheckPlan | null
}>()

const emit = defineEmits<{
  'update:show': [boolean]
}>()

const message = useMessage()

const open = computed({
  get: () => props.show,
  set: (v: boolean) => emit('update:show', v),
})

const scores = computed(() => {
  const list = props.detail?.record?.scores ?? []
  return [...list].sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0) || a.itemId - b.itemId)
})

const issues = computed(() => props.detail?.record?.issues ?? [])

/** 有结论才算已打分；执行中默认 score=0 不能当扣分。 */
function isScoreGraded(s: QcCheckPlanScore): boolean {
  return !!(s.result || '').trim()
}

const unscoredScores = computed(() => scores.value.filter((s) => !isScoreGraded(s)))

const deductScores = computed(() =>
  scores.value.filter((s) => {
    if (!isScoreGraded(s)) return false
    const result = (s.result || '').toUpperCase()
    if (result === 'FAIL' || result === 'NO') return true
    if (result === 'NA') return false
    return s.maxScore > 0 && s.score < s.maxScore
  }),
)

const allScoresUngraded = computed(
  () => scores.value.length > 0 && unscoredScores.value.length === scores.value.length,
)

function planStatusType(status: string): 'default' | 'info' | 'success' | 'warning' | 'error' {
  if (status === 'CLOSED' || status === 'DONE') return 'success'
  if (status === 'IMPROVING') return 'warning'
  if (status === 'IN_PROGRESS') return 'info'
  if (status === 'CANCELLED') return 'error'
  return 'default'
}

function scoreResultType(result: string | null | undefined): 'default' | 'success' | 'error' | 'warning' {
  if (result === 'PASS' || result === 'YES') return 'success'
  if (result === 'FAIL' || result === 'NO') return 'error'
  if (result === 'NA') return 'default'
  return 'warning'
}

function issueStatusType(status: number): 'default' | 'success' | 'error' | 'warning' {
  return qcIssueStatusType(status)
}

function followupType(result: string | null | undefined): 'default' | 'success' | 'error' {
  if (result === 'EFFECTIVE') return 'success'
  if (result === 'INEFFECTIVE') return 'error'
  return 'default'
}

function formatAt(raw: string | null | undefined): string {
  if (!raw) return '—'
  return formatDateTime(raw) || String(raw).replace('T', ' ').slice(0, 19)
}

function evidenceLabel(form: CheckEvidenceForm): string {
  const name = (form.name || '').trim()
  const labels = (form.labels || []).filter(Boolean)
  if (name && labels.length) return `${name}（${labels.join('、')}）`
  if (name) return name
  if (labels.length) return `证据（${labels.join('、')}）`
  return `证据${form.key}`
}

function deductText(s: QcCheckPlanScore): string {
  if (!isScoreGraded(s)) return ''
  const lost = Math.max(0, (s.maxScore || 0) - (s.score || 0))
  if (lost <= 0) return ''
  return `扣 ${lost} 分`
}

function scorePtsText(s: QcCheckPlanScore): string {
  if (!isScoreGraded(s)) return `—/${s.maxScore}`
  return `${s.score}/${s.maxScore}`
}

const evidenceShow = ref(false)
const evidenceTitle = ref('完成证据')
const evidenceConfig = ref<SheetConfigData | null>(null)
const evidenceRecord = ref<RecordData | null>(null)
const evidenceKey = ref(0)

function openEvidence(form: CheckEvidenceForm, titlePrefix?: string) {
  const cfg = parseEvidenceConfig(form.config)
  const data = parseEvidenceRecord(form.data, false)
  if (!cfg?.items?.length) {
    message.info('该证据无表单')
    return
  }
  if (!data) {
    message.info('该证据尚未填写')
    return
  }
  const label = evidenceLabel(form)
  evidenceTitle.value = titlePrefix ? `${titlePrefix} · ${label}` : label
  evidenceConfig.value = cfg
  evidenceRecord.value = data
  evidenceKey.value += 1
  evidenceShow.value = true
}

function openScoreEvidence(score: QcCheckPlanScore, form: CheckEvidenceForm) {
  openEvidence(form, score.itemContent || '条目')
}

function openIssueEvidence(issue: QcCheckPlanIssue, form: CheckEvidenceForm) {
  openEvidence(form, issue.description || '整改问题')
}
</script>

<template>
  <NModal
    v-model:show="open"
    preset="card"
    title="质控检查详情"
    style="width: min(820px, 96vw)"
    :bordered="false"
    :segmented="{ content: true }"
  >
    <NSpin :show="!!props.loading" :rotate="false" :size="72">
      <template #icon><NurseLoading :size="72" text="" bare /></template>
      <template #description>加载中…</template>
      <template v-if="props.detail">
        <NScrollbar style="max-height: min(72vh, 680px)">
          <div class="detail-inner">
            <NDescriptions label-placement="left" :column="2" size="small" class="block">
              <NDescriptionsItem label="单号">{{ props.detail.planNo }}</NDescriptionsItem>
              <NDescriptionsItem label="状态">
                <NTag size="small" :type="planStatusType(props.detail.status)" :bordered="false">
                  {{ props.detail.statusLabel }}
                </NTag>
              </NDescriptionsItem>
              <NDescriptionsItem label="标题" :span="2">{{ props.detail.title }}</NDescriptionsItem>
              <NDescriptionsItem label="检查表">
                {{ props.detail.checklistName || props.detail.checklistCode || '—' }}
              </NDescriptionsItem>
              <NDescriptionsItem label="计划日">{{ props.detail.plannedDate || '—' }}</NDescriptionsItem>
              <NDescriptionsItem label="病区">
                {{ props.detail.wardName || props.detail.wardCode || '—' }}
              </NDescriptionsItem>
              <NDescriptionsItem label="执行人">
                {{ props.detail.assigneeName || props.detail.assigneeEmpNo || '—' }}
              </NDescriptionsItem>
              <NDescriptionsItem v-if="props.detail.record" label="得分">
                <template v-if="allScoresUngraded || !props.detail.record.scores?.length">
                  <NTag size="small" :bordered="false">未打分</NTag>
                  <span class="muted"> · 满分 {{ props.detail.record.scoreMax }}</span>
                </template>
                <template v-else>
                  {{ props.detail.record.scoreGot }}/{{ props.detail.record.scoreMax }}
                  <span v-if="props.detail.record.passRate != null && unscoredScores.length === 0">
                    （{{ props.detail.record.passRate }}%）
                  </span>
                  <span v-if="unscoredScores.length" class="muted">
                    · 尚有 {{ unscoredScores.length }} 项未打分
                  </span>
                </template>
              </NDescriptionsItem>
              <NDescriptionsItem
                v-if="props.detail.record?.checkerName || props.detail.record?.checkedAt"
                label="检查人"
              >
                {{ props.detail.record?.checkerName || props.detail.record?.checkerEmpNo || '—' }}
                <span v-if="props.detail.record?.checkedAt" class="muted">
                  · {{ formatAt(props.detail.record.checkedAt) }}
                </span>
              </NDescriptionsItem>
              <NDescriptionsItem v-if="props.detail.record?.summary" label="小结" :span="2">
                <div class="pre">{{ props.detail.record.summary }}</div>
              </NDescriptionsItem>
              <NDescriptionsItem v-if="props.detail.remark" label="备注" :span="2">
                {{ props.detail.remark }}
              </NDescriptionsItem>
            </NDescriptions>

            <template v-if="props.detail.record">
              <div v-if="unscoredScores.length && !allScoresUngraded" class="unscored-box">
                <div class="unscored-title">未打分（{{ unscoredScores.length }} 项）</div>
                <ul class="deduct-list">
                  <li v-for="s in unscoredScores" :key="`u-${s.id}`">
                    {{ s.itemContent || '—' }}
                  </li>
                </ul>
              </div>
              <div v-if="deductScores.length" class="deduct-box">
                <div class="deduct-title">扣分摘要（{{ deductScores.length }} 项）</div>
                <ul class="deduct-list">
                  <li v-for="s in deductScores" :key="`d-${s.id}`">
                    <span class="deduct-pts">{{ deductText(s) || s.resultLabel || '未满分' }}</span>
                    <span>{{ s.itemContent || '—' }}</span>
                    <span v-if="s.remark" class="muted"> · {{ s.remark }}</span>
                  </li>
                </ul>
              </div>

              <div class="section-title">检查打分</div>
              <div v-if="scores.length === 0" class="hint">暂无打分条目</div>
              <ul v-else class="score-list">
                <li
                  v-for="s in scores"
                  :key="s.id"
                  class="score-item"
                  :class="{
                    'is-fail':
                      isScoreGraded(s) &&
                      ((s.result || '').toUpperCase() === 'FAIL' ||
                        (s.result || '').toUpperCase() === 'NO'),
                    'is-ungraded': !isScoreGraded(s),
                  }"
                >
                  <div class="score-head">
                    <NTag size="tiny" :bordered="false">{{ s.itemRoleLabel }}</NTag>
                    <span class="score-pts">{{ scorePtsText(s) }}</span>
                    <NTag v-if="!isScoreGraded(s)" size="tiny" type="warning" :bordered="false">
                      未打分
                    </NTag>
                    <NTag v-else-if="deductText(s)" size="tiny" type="error" :bordered="false">
                      {{ deductText(s) }}
                    </NTag>
                    <NTag
                      v-if="s.resultLabel"
                      size="tiny"
                      :type="scoreResultType(s.result)"
                      :bordered="false"
                    >
                      {{ s.resultLabel }}
                    </NTag>
                  </div>
                  <div class="score-body">{{ s.itemContent || '—' }}</div>
                  <div v-if="s.remark" class="score-remark">备注：{{ s.remark }}</div>
                  <ul v-if="(s.evidenceForms || []).length" class="sub-lines">
                    <li
                      v-for="form in s.evidenceForms || []"
                      :key="`se-${s.id}-${form.key}`"
                      class="sub-line"
                    >
                      <span class="sub-label">
                        证据 · {{ evidenceLabel(form) }}
                        <NTag size="tiny" :bordered="false" class="sub-status">
                          {{ form.statusLabel || (form.done ? '已完成' : '未填') }}
                        </NTag>
                      </span>
                      <NButton
                        size="tiny"
                        quaternary
                        type="primary"
                        :disabled="!(form.data || '').toString().trim()"
                        @click="openScoreEvidence(s, form)"
                      >
                        查看
                      </NButton>
                    </li>
                  </ul>
                </li>
              </ul>

              <div class="section-title">整改问题</div>
              <div v-if="issues.length === 0" class="hint">暂无整改问题</div>
              <ul v-else class="issue-list">
                <li v-for="iss in issues" :key="iss.id" class="issue-item">
                  <div class="issue-head">
                    <NTag size="tiny" :type="issueStatusType(iss.status)" :bordered="false">
                      {{ iss.statusLabel }}
                    </NTag>
                    <NTag v-if="iss.severityLabel" size="tiny" :bordered="false">
                      {{ iss.severityLabel }}
                    </NTag>
                    <span v-if="iss.ownerName || iss.ownerEmpNo" class="muted">
                      责任人 {{ iss.ownerName || iss.ownerEmpNo }}
                    </span>
                  </div>
                  <div class="issue-body">{{ iss.description || '—' }}</div>
                  <div v-if="iss.itemContent" class="muted issue-meta">关联：{{ iss.itemContent }}</div>
                  <div v-if="iss.doneNote" class="score-remark">完成说明：{{ iss.doneNote }}</div>
                  <div v-if="iss.followupResultLabel || iss.followupNote" class="issue-followup">
                    <NTag
                      v-if="iss.followupResultLabel"
                      size="tiny"
                      :type="followupType(iss.followupResult)"
                      :bordered="false"
                    >
                      追踪 · {{ iss.followupResultLabel }}
                    </NTag>
                    <span v-if="iss.followupNote" class="muted">{{ iss.followupNote }}</span>
                  </div>
                  <ul v-if="(iss.evidenceForms || []).length" class="sub-lines">
                    <li
                      v-for="form in iss.evidenceForms || []"
                      :key="`ie-${iss.id}-${form.key}`"
                      class="sub-line"
                    >
                      <span class="sub-label">
                        证据 · {{ evidenceLabel(form) }}
                        <NTag size="tiny" :bordered="false" class="sub-status">
                          {{ form.statusLabel || (form.done ? '已完成' : '未填') }}
                        </NTag>
                      </span>
                      <NButton
                        size="tiny"
                        quaternary
                        type="primary"
                        :disabled="!(form.data || '').toString().trim()"
                        @click="openIssueEvidence(iss, form)"
                      >
                        查看
                      </NButton>
                    </li>
                  </ul>
                </li>
              </ul>
            </template>
            <div v-else class="hint">计划尚未开查，暂无打分与证据。</div>
          </div>
        </NScrollbar>
      </template>
      <NEmpty v-else description="暂无详情" />
    </NSpin>
  </NModal>

  <NModal
    v-model:show="evidenceShow"
    preset="card"
    :title="evidenceTitle"
    style="width: min(560px, 94vw)"
    :bordered="false"
    :segmented="{ content: true }"
  >
    <NScrollbar style="max-height: min(62vh, 560px)">
      <div class="evidence-inner">
        <SheetForm
          v-if="evidenceConfig"
          :key="`ck-plan-ev-${evidenceKey}`"
          :config="evidenceConfig"
          :record="evidenceRecord ?? undefined"
          interaction-mode="disabled"
        />
      </div>
    </NScrollbar>
  </NModal>
</template>

<style scoped src="./MyCheckPlanDetailModal.css"></style>
