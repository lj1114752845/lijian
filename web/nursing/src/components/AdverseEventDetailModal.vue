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
import {
  type AdverseActionSummary,
  type AdverseEventItem,
  type AdverseEvidenceForm,
} from '../api/adverseEvents'
import {
  adverseActionStatusType,
  adverseEventStatusType,
} from '../utils/adverseEventStatus'
import { formatDateTime } from '../utils/format'
import NurseLoading from '../components/NurseLoading.vue'

const props = defineProps<{
  show: boolean
  loading?: boolean
  event: AdverseEventItem | null
  title?: string
}>()

const emit = defineEmits<{
  'update:show': [boolean]
}>()

const message = useMessage()

const open = computed({
  get: () => props.show,
  set: (v: boolean) => emit('update:show', v),
})

const actions = computed(() => {
  const list = props.event?.actions ?? []
  return [...list].sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0) || a.id - b.id)
})

function formatOccurred(raw: string | null | undefined): string {
  if (!raw) return '—'
  return formatDateTime(raw) || String(raw).replace('T', ' ').slice(0, 19)
}

function evidenceLabel(form: AdverseEvidenceForm): string {
  const name = (form.name || '').trim()
  const labels = (form.labels || []).filter(Boolean)
  if (name && labels.length) return `${name}（${labels.join('、')}）`
  if (name) return name
  if (labels.length) return `证据（${labels.join('、')}）`
  return `证据${form.key}`
}

function hasSubs(a: AdverseActionSummary): boolean {
  return (a.evidenceForms?.length ?? 0) > 0
}

/** —— 证据只读 —— */
const evidenceShow = ref(false)
const evidenceTitle = ref('完成证据')
const evidenceConfig = ref<SheetConfigData | null>(null)
const evidenceRecord = ref<RecordData | null>(null)
const evidenceKey = ref(0)

function parseEvidenceConfig(raw: string): SheetConfigData | null {
  try {
    const cfg = JSON.parse(raw) as SheetConfigData
    return cfg && Array.isArray(cfg.items) ? cfg : null
  } catch {
    return null
  }
}

function parseEvidenceData(raw: string | null | undefined): RecordData | null {
  if (!raw?.trim()) return null
  try {
    return JSON.parse(raw) as RecordData
  } catch {
    return null
  }
}

function openEvidence(form: AdverseEvidenceForm) {
  const cfg = parseEvidenceConfig(form.config)
  const data = parseEvidenceData(form.data)
  if (!cfg?.items?.length) {
    message.info('该证据无表单')
    return
  }
  if (!data) {
    message.info('该证据尚未填写')
    return
  }
  evidenceTitle.value = evidenceLabel(form)
  evidenceConfig.value = cfg
  evidenceRecord.value = data
  evidenceKey.value += 1
  evidenceShow.value = true
}
</script>

<template>
  <NModal
    v-model:show="open"
    preset="card"
    :title="title || '不良事件详情'"
    style="width: min(720px, 94vw)"
    :bordered="false"
    :segmented="{ content: true }"
  >
    <NSpin :show="!!loading" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
      <div v-if="!event && !loading" class="empty-wrap">
        <NEmpty description="暂无详情" />
      </div>
      <template v-else-if="event">
        <NScrollbar style="max-height: min(70vh, 640px)">
          <div class="detail-inner">
            <NDescriptions label-placement="left" :column="2" size="small" class="block">
              <NDescriptionsItem label="单号">{{ event.eventNo }}</NDescriptionsItem>
              <NDescriptionsItem label="状态">
                <NTag size="small" :type="adverseEventStatusType(event.status)" :bordered="false">
                  {{ event.statusLabel }}
                </NTag>
              </NDescriptionsItem>
              <NDescriptionsItem label="类型">{{ event.eventTypeLabel }}</NDescriptionsItem>
              <NDescriptionsItem label="等级">{{ event.severityLabel }}</NDescriptionsItem>
              <NDescriptionsItem label="分类">{{ event.occurrenceKindLabel || '—' }}</NDescriptionsItem>
              <NDescriptionsItem label="发生时间">{{ formatOccurred(event.occurredAt) }}</NDescriptionsItem>
              <NDescriptionsItem label="病区">
                {{ event.wardName || event.wardCode || '—' }}
              </NDescriptionsItem>
              <NDescriptionsItem label="患者">
                <template v-if="event.bedNo && event.patientName">
                  {{ event.bedNo }}床 {{ event.patientName }}
                </template>
                <template v-else>{{ event.patientName || event.bedNo || '—' }}</template>
              </NDescriptionsItem>
              <NDescriptionsItem label="上报人">
                {{ event.reporterName || event.reporterEmpNo || '—' }}
              </NDescriptionsItem>
              <NDescriptionsItem label="提交时间">
                {{ formatOccurred(event.submittedAt) }}
              </NDescriptionsItem>
              <NDescriptionsItem label="标题" :span="2">{{ event.title }}</NDescriptionsItem>
              <NDescriptionsItem label="经过" :span="2">
                <div class="pre">{{ event.description || '—' }}</div>
              </NDescriptionsItem>
              <NDescriptionsItem label="即时处置" :span="2">
                <div class="pre">{{ event.immediateAction || '—' }}</div>
              </NDescriptionsItem>
              <NDescriptionsItem v-if="event.status === 'RETURNED'" label="退回意见" :span="2">
                <div class="pre warn">{{ event.reviewComment || '—' }}</div>
              </NDescriptionsItem>
              <NDescriptionsItem v-if="event.closedAt" label="结案时间" :span="2">
                {{ formatOccurred(event.closedAt) }}
              </NDescriptionsItem>
            </NDescriptions>

            <div class="section-title">整改措施</div>
            <div v-if="actions.length === 0" class="hint">暂无措施（质控指派后显示）</div>
            <ul v-else class="action-list">
              <li v-for="a in actions" :key="a.id" class="action-item">
                <div class="action-head">
                  <NTag size="small" :type="adverseActionStatusType(a.status)" :bordered="false">
                    {{ a.statusLabel }}
                  </NTag>
                  <span class="owner">{{ a.ownerName || a.ownerEmpNo || '未指派' }}</span>
                  <span v-if="a.dueDate" class="due">完成日 {{ a.dueDate }}</span>
                </div>
                <div class="action-body">{{ a.content }}</div>
                <div v-if="a.followupResultLabel || a.followupNote" class="followup">
                  <span v-if="a.followupResultLabel">追踪：{{ a.followupResultLabel }}</span>
                  <span v-if="a.followupNote"> · {{ a.followupNote }}</span>
                </div>

                <div v-if="!hasSubs(a)" class="hint slim">责任人确认完成（无证据子项）</div>
                <ul v-else class="sub-lines">
                  <li
                    v-for="form in a.evidenceForms || []"
                    :key="`e-${a.id}-${form.key}`"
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
                      :disabled="!form.data"
                      @click="openEvidence(form)"
                    >
                      查看
                    </NButton>
                  </li>
                </ul>
              </li>
            </ul>
          </div>
        </NScrollbar>
      </template>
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
          :key="`ae-ev-${evidenceKey}`"
          :config="evidenceConfig"
          :record="evidenceRecord ?? undefined"
          interaction-mode="disabled"
        />
      </div>
    </NScrollbar>
  </NModal>
</template>

<style scoped>
.detail-inner {
  padding-right: 4px;
}

.block {
  margin-bottom: 12px;
}

.section-title {
  margin: 8px 0 8px;
  font-size: 13px;
  font-weight: 700;
}

.hint {
  font-size: 12px;
  color: var(--color-text-muted);
  padding: 8px 0 4px;
}

.hint.slim {
  padding: 4px 0 0;
}

.pre {
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.45;
}

.pre.warn {
  color: var(--color-error);
}

.action-list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.action-item {
  padding: 10px 0;
  border-bottom: 1px solid var(--color-border);
}

.action-item:last-child {
  border-bottom: none;
}

.action-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
  font-size: 12px;
  color: var(--color-text-muted);
}

.action-body {
  font-size: 13px;
  line-height: 1.45;
  white-space: pre-wrap;
  word-break: break-word;
}

.followup {
  margin-top: 6px;
  font-size: 12px;
  color: var(--color-text-muted);
}

.sub-lines {
  list-style: none;
  margin: 8px 0 0;
  padding: 0;
}

.sub-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 4px 0;
}

.sub-label {
  font-size: 12px;
  color: var(--color-text);
  overflow-wrap: anywhere;
}

.sub-status {
  margin-left: 6px;
  vertical-align: middle;
}

.empty-wrap {
  padding: 24px 0;
}

.evidence-inner {
  padding: 4px 2px 8px;
}

/* 抽屉舞台：灰底衬 CE 白纸，避免与纸张同色糊成一片 */
.drawer-spin {
  --ae-sheet-stage-bg: var(--mix-color-text-8-color-surface);
  flex: 1;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--ae-sheet-stage-bg);
}

.drawer-spin :deep(.n-spin-container),
.drawer-spin :deep(.n-spin-content) {
  flex: 1;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--ae-sheet-stage-bg);
}

.drawer-scroll {
  flex: 1;
  min-height: 0;
  height: 100%;
  background: var(--ae-sheet-stage-bg);
}

.drawer-stage {
  padding: 16px 20px 28px;
  background: var(--ae-sheet-stage-bg);
  min-height: 100%;
  box-sizing: border-box;
}

.drawer-stage :deep(.sheet-ce-shell),
.drawer-stage :deep(.sheet-ce-shell__paper),
.drawer-stage :deep(.sheet-ce-shell__editor-host) {
  background: var(--color-surface);
}
</style>
