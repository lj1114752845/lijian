<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { NButton, NDescriptions, NDescriptionsItem, NModal, NScrollbar, NSpin, NTag } from 'naive-ui'
import {
  getBedsideWorkDetail,
  type BedsideEntryItem,
  type BedsideEventItem,
  type BedsideFlowStepItem,
  type BedsideWorkDetail,
} from '../api/bedsideWorks'
import { bedsideStatusLabel, bedsideCategoryLabel } from '../utils/bedsideWorkLabels'
import { formatDateTime } from '../utils/format'
import SheetRecordViewModal from './SheetRecordViewModal.vue'
import NurseLoading from './NurseLoading.vue'

const props = defineProps<{
  show: boolean
  workId: string
  /** 床号+姓名（缺省时回退诊疗号） */
  patientLabel?: string
}>()

const emit = defineEmits<{
  'update:show': [value: boolean]
}>()

const loading = ref(false)
const error = ref('')
const detail = ref<BedsideWorkDetail | null>(null)

watch(
  () => [props.show, props.workId] as const,
  async ([show, id]) => {
    if (!show || !id.trim()) return
    loading.value = true
    error.value = ''
    detail.value = null
    try {
      const res = await getBedsideWorkDetail(id.trim())
      detail.value = res
    } catch (e) {
      error.value = e instanceof Error ? e.message : '加载床旁详情失败'
    } finally {
      loading.value = false
    }
  },
  { immediate: true },
)

const currentAction = computed(() =>
  (detail.value?.nextAction || detail.value?.currentAction || '').trim().toUpperCase(),
)

/** 主链步骤：启用项或已有执行事件的停用历史项，按 sortNo 升序。 */
const linearSteps = computed(() =>
  (detail.value?.flowSteps ?? [])
    .filter((s) => !s.isEntry && (s.enabled !== false || eventOf(s.action) !== null))
    .slice()
    .sort((a, b) => a.sortNo - b.sortNo),
)

const entries = computed(() =>
  (detail.value?.entries ?? [])
    .filter((s) => s.enabled !== false || eventOf(s.action) !== null)
    .slice()
    .sort((a, b) => a.sortNo - b.sortNo),
)

function eventOf(action: string): BedsideEventItem | null {
  const code = action.trim().toUpperCase()
  return (detail.value?.events ?? []).find((e) => (e.action ?? '').trim().toUpperCase() === code) ?? null
}

/** 归档文书引用：记录 id 在事件 payload，文书码在步骤 uiOptions（独立入口也可由 entry/payload 给出）。 */
type SheetRef = { sheetCode: string; recordId: string }

function readStr(src: Record<string, unknown> | null | undefined, key: string): string {
  const v = src?.[key]
  return v == null ? '' : String(v).trim()
}

function sheetRefOf(sheetCode: string, payload: Record<string, unknown> | null | undefined): SheetRef | null {
  const recordId = readStr(payload, 'recordId')
  const code = sheetCode.trim() || readStr(payload, 'sheetCode')
  return recordId && code ? { sheetCode: code, recordId } : null
}

function sheetOfLinear(step: BedsideFlowStepItem): SheetRef | null {
  const event = eventOf(step.action)
  if (!event) return null
  return sheetRefOf(readStr(step.uiOptions, 'sheetCode'), event.payload)
}

function sheetOfEntry(entry: BedsideEntryItem): SheetRef | null {
  const event = eventOf(entry.action)
  if (!event) return null
  return sheetRefOf(entry.sheetCode ?? '', event.payload)
}

const sheetShow = ref(false)
const sheetCode = ref('')
const sheetRecordId = ref('')
const sheetName = ref('')

function openSheet(sheet: SheetRef, name: string) {
  sheetCode.value = sheet.sheetCode
  sheetRecordId.value = sheet.recordId
  sheetName.value = name
  sheetShow.value = true
}

function openSheetForStep(step: BedsideFlowStepItem) {
  const sheet = sheetOfLinear(step)
  if (sheet) openSheet(sheet, step.actionName || step.action)
}

function openSheetForEntry(entry: BedsideEntryItem) {
  const sheet = sheetOfEntry(entry)
  if (sheet) openSheet(sheet, entry.actionName || entry.action)
}

function stepState(action: string): 'done' | 'pending' | 'todo' {
  if (eventOf(action)) return 'done'
  return action.trim().toUpperCase() === currentAction.value ? 'pending' : 'todo'
}

function stepLabel(state: 'done' | 'pending' | 'todo'): string {
  if (state === 'done') return '已完成'
  return state === 'pending' ? '待执行' : '未开始'
}

function stepTypeLabel(stepType: string): string {
  switch (stepType.trim().toUpperCase()) {
    case 'RECORD':
      return '文书'
    case 'TOUR':
      return '巡视'
    default:
      return '执行'
  }
}

function eventMeta(event: BedsideEventItem | null): string {
  if (!event) return ''
  return [
    formatDateTime(event.eventAt),
    event.operName ? `执行 ${event.operName}` : '',
    event.otherName ? `复核 ${event.otherName}` : '',
    outboundLabel(event.outboundStatus),
  ]
    .filter(Boolean)
    .join(' · ')
}

function outboundLabel(raw: string | null | undefined): string {
  switch ((raw ?? '').trim().toUpperCase()) {
    case 'SUCCESS':
      return '已回写 HIS'
    case 'LOCAL':
      return '本地留痕'
    default:
      return ''
  }
}

const statusTagType = computed<'success' | 'error' | 'warning'>(() => {
  const status = detail.value?.status
  if (status === 1) return 'success'
  if (status === 2 || status === 3 || status === 4) return 'error'
  return 'warning'
})

const statusText = computed(() => {
  if (!detail.value) return ''
  const base = bedsideStatusLabel(detail.value.status)
  if (detail.value.overdue && detail.value.status === -1) {
    return `${base} · 逾期 ${detail.value.overdueMinutes} 分钟`
  }
  return base
})
</script>

<template>
  <NModal
    :show="props.show"
    preset="card"
    title="床旁执行详情"
    style="width: 620px; max-width: 94vw"
    @update:show="emit('update:show', $event)"
  >
    <NSpin :show="loading" :rotate="false" :size="72">
      <template #icon><NurseLoading :size="72" text="" bare /></template>
      <template #description>加载中…</template>
      <div v-if="error" class="detail-error">{{ error }}</div>
      <template v-else-if="detail">
        <div class="detail-head">
          <span class="detail-title">{{ detail.title || '—' }}</span>
          <NTag size="small" :bordered="false" :type="statusTagType">{{ statusText }}</NTag>
        </div>

        <NDescriptions bordered :column="2" size="small" label-placement="left">
          <NDescriptionsItem label="类型">{{ bedsideCategoryLabel(detail.category) }}</NDescriptionsItem>
          <NDescriptionsItem label="病人">
            {{ props.patientLabel || detail.cureNo }}
          </NDescriptionsItem>
          <NDescriptionsItem v-if="detail.barcode" label="条码">{{ detail.barcode }}</NDescriptionsItem>
          <NDescriptionsItem label="计划时间">{{ formatDateTime(detail.planTime) }}</NDescriptionsItem>
          <NDescriptionsItem label="开始时间">{{ formatDateTime(detail.startedAt) }}</NDescriptionsItem>
          <NDescriptionsItem label="结束时间">{{ formatDateTime(detail.endedAt) }}</NDescriptionsItem>
        </NDescriptions>

        <NScrollbar style="max-height: min(56vh, 520px)">
          <h4>流程执行</h4>
          <div v-if="!linearSteps.length" class="muted">流程配置为空或已停用</div>
          <div v-for="(step, i) in linearSteps" :key="step.action" class="step-row">
            <div class="rail" :class="stepState(step.action)">
              <i class="rail-line top" :class="{ hidden: i === 0 }"></i>
              <i class="rail-dot"></i>
              <i class="rail-line bottom" :class="{ hidden: i === linearSteps.length - 1 }"></i>
            </div>
            <div class="step-main">
              <div class="step-head">
                <span class="step-name">{{ step.actionName || step.action }}</span>
                <span class="step-state" :class="stepState(step.action)">
                  {{ stepLabel(stepState(step.action)) }}
                </span>
              </div>
              <div class="muted">{{ stepTypeLabel(step.stepType) }} · {{ step.action }}</div>
              <div v-if="eventMeta(eventOf(step.action))" class="muted">
                {{ eventMeta(eventOf(step.action)) }}
              </div>
              <NButton
                v-if="sheetOfLinear(step)"
                size="tiny"
                text
                type="primary"
                class="sheet-link"
                @click="openSheetForStep(step)"
              >
                查看文书
              </NButton>
            </div>
          </div>

          <template v-if="entries.length">
            <h4>独立入口</h4>
            <div v-for="(entry, i) in entries" :key="entry.action" class="entry-row" :class="{ first: i === 0 }">
              <div class="step-main">
                <div class="step-head">
                  <span class="step-name">{{ entry.actionName || entry.action }}</span>
                  <span class="step-state" :class="eventOf(entry.action) ? 'done' : 'todo'">
                    {{ eventOf(entry.action) ? '已执行' : '未执行' }}
                  </span>
                </div>
                <div class="muted">独立入口 · {{ entry.action }}</div>
                <div v-if="eventMeta(eventOf(entry.action))" class="muted">
                  {{ eventMeta(eventOf(entry.action)) }}
                </div>
                <NButton
                  v-if="sheetOfEntry(entry)"
                  size="tiny"
                  text
                  type="primary"
                  class="sheet-link"
                  @click="openSheetForEntry(entry)"
                >
                  查看文书
                </NButton>
              </div>
            </div>
          </template>
        </NScrollbar>

        <p class="detail-hint">只读视图；床旁执行请在 PDA 上完成。</p>
      </template>
    </NSpin>
  </NModal>

  <SheetRecordViewModal
    v-model:show="sheetShow"
    :sheet-code="sheetCode"
    :record-id="sheetRecordId"
    :cure-no="detail?.cureNo ?? ''"
    :ward-code="detail?.wardCode ?? null"
    :sheet-name="sheetName"
  />
</template>

<style scoped>
.detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.detail-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--color-text);
  overflow-wrap: anywhere;
}

.detail-error {
  padding: 24px 0;
  text-align: center;
  color: rgb(var(--color-error-rgb));
  font-size: 13px;
}

h4 {
  margin: 14px 0 8px;
  font-size: 13px;
}

.muted {
  color: var(--color-text-muted);
  font-size: 12px;
}

.step-row {
  display: flex;
  align-items: stretch;
  gap: 8px;
}

/* 点锚定到首行标题中心：step-main 上内边距 8 + step-head 高 22 / 2 = 19。 */
.rail {
  position: relative;
  flex: none;
  width: 12px;
}

.rail-line {
  position: absolute;
  left: 5px;
  width: 2px;
  background: rgba(var(--color-text-muted-rgb), 0.45);
}

.rail-line.top {
  top: 0;
  height: 14px;
}

.rail-line.bottom {
  top: 24px;
  bottom: 0;
  min-height: 6px;
}

.rail-line.hidden {
  background: transparent;
}

.rail-dot {
  position: absolute;
  left: 1px;
  top: 14px;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  border: 2px solid var(--color-border);
  background: var(--color-surface);
  box-sizing: border-box;
}

.rail.done .rail-dot {
  border-color: var(--color-success);
  background: var(--color-success);
}

.rail.pending .rail-dot {
  border-color: var(--color-warning);
  background: rgba(var(--color-warning-rgb), 0.16);
}

.step-main {
  flex: 1 1 auto;
  min-width: 0;
  padding: 8px 0 12px;
}

.entry-row {
  padding: 8px 0;
  border-top: 1px dashed var(--color-border);
}

.entry-row.first {
  border-top: none;
}

.entry-row .step-main {
  padding: 0;
}

.sheet-link {
  margin-top: 4px;
  font-size: 12px;
}

.step-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  min-height: 22px;
}

.step-name {
  font-size: 13px;
  font-weight: 600;
  overflow-wrap: anywhere;
}

.step-state {
  flex: none;
  font-size: 12px;
}

.step-state.done {
  color: var(--color-success-text);
}

.step-state.pending {
  color: var(--color-warning-text);
}

.step-state.todo {
  color: var(--color-text-muted);
}

.detail-hint {
  margin: 12px 0 0;
  font-size: 12px;
  color: var(--color-text-muted);
}
</style>
