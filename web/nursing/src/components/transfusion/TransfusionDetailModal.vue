<script setup lang="ts">
import { computed, ref } from 'vue'
import { NButton, NModal, NScrollbar, NSpin, NTag } from 'naive-ui'
import type {
  BloodBagItem,
  BloodCheckItem,
  BloodEventItem,
  BloodFlowStepItem,
  TransfusionDetail,
} from '../../api/transfusion'
import NurseLoading from '../NurseLoading.vue'
import SheetRecordViewModal from '../SheetRecordViewModal.vue'
import { bloodCheckStatusLabel, bloodCheckTypeLabel } from '../../utils/bedsideWorkLabels'
import { bagStatusText, caseStatusText, fmtTime, outboundLabel } from '../../utils/transfusionLabels'

/** 按血袋查看：流程时间轴 / 核对记录 / 独立入口，与移动端输血详情一致。 */
const props = defineProps<{
  show: boolean
  loading: boolean
  detail: TransfusionDetail | null
  bagId: string
}>()

const emit = defineEmits<{
  'update:show': [value: boolean]
}>()

type TagType = 'default' | 'primary' | 'info' | 'success' | 'warning' | 'error'
type StepState = 'done' | 'pending' | 'todo' | 'aborted'
type SheetRef = { sheetCode: string; recordId: string }

const bag = computed<BloodBagItem | null>(() => {
  const detail = props.detail
  if (!detail) return null
  return detail.bags.find((b) => b.id === props.bagId) ?? detail.bags[0] ?? null
})

const bagEvents = computed<BloodEventItem[]>(() => {
  const bagId = bag.value?.id
  if (!bagId) return []
  return (props.detail?.events ?? []).filter((e) => e.category === 'BLOOD' && e.bagId === bagId)
})

function str(raw: unknown): string {
  return String(raw ?? '').trim()
}

function eventOf(action: string): BloodEventItem | null {
  const code = action.trim().toUpperCase()
  return bagEvents.value.find((e) => (e.action ?? '').trim().toUpperCase() === code) ?? null
}

/** 主链步骤：启用项或当前血袋已执行的停用历史项。 */
const steps = computed<BloodFlowStepItem[]>(() =>
  (props.detail?.flowSteps ?? [])
    .filter((s) => !s.isEntry && (s.enabled !== false || eventOf(s.action) !== null))
    .slice()
    .sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0)),
)

/** 独立入口：与主链分开、固定放最下面，停用项仅保留当前血袋历史。 */
const entries = computed<BloodFlowStepItem[]>(() =>
  (props.detail?.entries ?? [])
    .filter((s) => s.isEntry && (s.enabled !== false || eventOf(s.action) !== null))
    .slice()
    .sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0)),
)

const currentAction = computed(() => (bag.value?.currentAction ?? '').trim().toUpperCase())

/** 发血核血步骤停用且未执行时隐藏核对记录；已有历史 RECEIVE 时保留。 */
const receiveEnabled = computed(() => steps.value.some((s) => s.action.trim().toUpperCase() === 'RECEIVE'))

const checks = computed<BloodCheckItem[]>(() => {
  const bagId = bag.value?.id
  if (!bagId) return []
  return (props.detail?.checks ?? [])
    .filter((c) => c.bagId === bagId)
    .filter((c) => receiveEnabled.value || (c.checkType ?? '').trim().toUpperCase() !== 'ISSUE')
})

const cancelEvent = computed<BloodEventItem | null>(
  () => bagEvents.value.find((e) => (e.action ?? '').trim().toUpperCase() === 'CANCEL') ?? null,
)

const cancelNotice = computed(() => {
  const event = cancelEvent.value
  if (!event) return ''
  const payload = event.payload ?? {}
  const stage = str(payload.cancelStage).toUpperCase()
  const reason = str(payload.cancelReason)
  const title = stage === 'IN_PROGRESS' ? '执行中作废' : '已取消输血'
  return reason ? `${title}：${reason}` : title
})

function isAborted(event: BloodEventItem | null): boolean {
  return str(event?.payload?.terminationType).toUpperCase() === 'ABORTED'
}

function stepState(step: BloodFlowStepItem): StepState {
  const event = eventOf(step.action)
  if (!event) return step.action.trim().toUpperCase() === currentAction.value ? 'pending' : 'todo'
  return isAborted(event) ? 'aborted' : 'done'
}

function stepStateLabel(step: BloodFlowStepItem): string {
  const state = stepState(step)
  if (state === 'aborted') {
    const voided = str(eventOf(step.action)?.payload?.cancelStage).toUpperCase() === 'IN_PROGRESS'
    return voided ? '执行中作废' : '已中止'
  }
  if (state === 'done') return '已完成'
  return state === 'pending' ? '待执行' : '未开始'
}

function stepTagType(step: BloodFlowStepItem): TagType {
  switch (stepState(step)) {
    case 'done':
      return 'success'
    case 'pending':
      return 'warning'
    case 'aborted':
      return 'error'
    default:
      return 'default'
  }
}

function stepTypeLabel(stepType: string | null | undefined): string {
  switch ((stepType ?? '').trim().toUpperCase()) {
    case 'RECORD':
      return '文书'
    case 'TOUR':
      return '巡视'
    default:
      return '执行'
  }
}

function eventMeta(event: BloodEventItem | null): string {
  if (!event) return ''
  const payload = event.payload ?? {}
  const aborted = isAborted(event)
  const voided = str(payload.cancelStage).toUpperCase() === 'IN_PROGRESS'
  const abortReason = str(payload.abortReason)
  return [
    event.eventAt ? fmtTime(event.eventAt) : '',
    event.operName ? `执行 ${event.operName}` : '',
    event.otherName ? `复核 ${event.otherName}` : '',
    aborted ? `${voided ? '作废' : '中止'}${abortReason ? `：${abortReason}` : ''}` : '',
    outboundLabel(event.outboundStatus),
  ]
    .filter(Boolean)
    .join(' · ')
}

function entryMeta(entry: BloodFlowStepItem): string {
  const event = eventOf(entry.action)
  if (!event) return ''
  const cancelReason = str(event.payload?.cancelReason)
  return [
    fmtTime(event.eventAt),
    event.operName ? `执行 ${event.operName}` : '',
    event.otherName ? `复核 ${event.otherName}` : '',
    (event.action ?? '').trim().toUpperCase() === 'CANCEL' && cancelReason ? `原因：${cancelReason}` : '',
    outboundLabel(event.outboundStatus),
  ]
    .filter(Boolean)
    .join(' · ')
}

/** 主链只有文书步骤可回看已归档文书；recordId 由归档联动写入事件 payload。 */
function stepSheetRef(step: BloodFlowStepItem): SheetRef | null {
  if ((step.stepType ?? '').trim().toUpperCase() !== 'RECORD') return null
  return sheetRefOf(step)
}

function entrySheetRef(entry: BloodFlowStepItem): SheetRef | null {
  return sheetRefOf(entry)
}

function sheetRefOf(step: BloodFlowStepItem): SheetRef | null {
  const event = eventOf(step.action)
  if (!event) return null
  const payload = event.payload ?? {}
  const recordId = str(payload.recordId)
  const sheetCode = str(step.uiOptions?.sheetCode) || str(payload.sheetCode)
  return recordId && sheetCode ? { sheetCode, recordId } : null
}

const bagTagType = computed<TagType>(() => {
  const row = bag.value
  if (!row) return 'default'
  if (row.status === 1) return 'success'
  if (row.status === 2 || row.status === 3) return 'error'
  switch ((row.stage ?? '').trim().toUpperCase()) {
    case 'ISSUED':
    case 'RECEIVED':
      return 'info'
    case 'STARTED':
      return 'warning'
    case 'ENDED':
      return 'success'
    default:
      return 'default'
  }
})

const bagSub = computed(() => {
  const row = bag.value
  if (!row) return ''
  const bloodType = [row.abo, row.rh].map((v) => (v ?? '').trim()).filter(Boolean).join(' ')
  return [row.productName, bloodType, row.volumeText, row.crossmatchResult ? `配血 ${row.crossmatchResult}` : '']
    .filter((v) => (v ?? '').trim())
    .join(' · ')
})

const caseLine = computed(() => {
  const info = props.detail?.transfusion
  if (!info) return ''
  return [
    info.transfusionNo ? `病例 ${info.transfusionNo}` : '',
    info.requestNo ? `申请 ${info.requestNo}` : '',
    info.productSummary ? `成分 ${info.productSummary}` : '',
    info.totalVolume ? `总量 ${info.totalVolume}` : '',
    info.status ? `病例状态 ${caseStatusText(info.status)}` : '',
  ]
    .filter(Boolean)
    .join(' · ')
})

const kvRows = computed<Array<{ label: string; value: string }>>(() => {
  const row = bag.value
  if (!row) return []
  const patient = `${row.bedNo ? `${row.bedNo}床 ` : ''}${row.patientName ?? ''}`.trim() || row.cureNo
  const rows = [{ label: '病人', value: patient }]
  const add = (label: string, raw?: string | null) => {
    const value = (raw ?? '').trim()
    if (value) rows.push({ label, value: fmtTime(value) })
  }
  add('计划输血', row.planTime)
  add('发血时间', row.issueTime)
  add('核收时间', row.receivedAt)
  add('开始时间', row.startedAt)
  add('结束时间', row.endedAt)
  add('回收时间', row.returnedAt)
  return rows
})

function checkTagType(check: BloodCheckItem): TagType {
  return check.status === 1 ? 'success' : 'default'
}

function checkMeta(check: BloodCheckItem): string {
  return [
    check.checkTime ? fmtTime(check.checkTime) : '',
    [check.checkName, check.checkBy].filter((v) => (v ?? '').trim()).length
      ? `核对 ${check.checkName ?? check.checkBy}`
      : '',
    [check.otherName, check.otherBy].filter((v) => (v ?? '').trim()).length
      ? `复核 ${check.otherName ?? check.otherBy}`
      : '',
    check.result ? `结果 ${check.result}` : '',
  ]
    .filter(Boolean)
    .join(' · ')
}

const sheetShow = ref(false)
const sheetCode = ref('')
const sheetRecordId = ref('')
const sheetName = ref('')

function openSheetForStep(step: BloodFlowStepItem) {
  const sheet = stepSheetRef(step)
  if (sheet) openSheet(sheet, step.actionName || step.action)
}

function openSheetForEntry(entry: BloodFlowStepItem) {
  const sheet = entrySheetRef(entry)
  if (sheet) openSheet(sheet, entry.actionName || entry.action)
}

function openSheet(sheet: SheetRef, name: string) {
  sheetCode.value = sheet.sheetCode
  sheetRecordId.value = sheet.recordId
  sheetName.value = name
  sheetShow.value = true
}
</script>

<template>
  <NModal
    :show="props.show"
    preset="card"
    title="输血详情"
    style="width: 880px; max-width: 94vw"
    @update:show="emit('update:show', $event)"
  >
    <NSpin :show="props.loading" :rotate="false" :size="72">
      <template #icon><NurseLoading :size="72" text="" bare /></template>
      <template #description>加载中…</template>

      <div v-if="props.detail && !bag" class="empty">未找到血袋</div>
      <template v-else-if="bag">
        <NScrollbar style="max-height: min(64vh, 620px)">
          <div class="bag-card">
            <div class="bag-head">
              <span class="bag-no">{{ bag.bagNo || '—' }}</span>
              <NTag size="small" :bordered="false" :type="bagTagType">{{ bagStatusText(bag) }}</NTag>
            </div>
            <div v-if="bagSub" class="sub">{{ bagSub }}</div>
            <div v-if="caseLine" class="sub">{{ caseLine }}</div>
            <div class="kv-grid">
              <div v-for="row in kvRows" :key="row.label" class="kv">
                <span class="kv-label">{{ row.label }}</span>
                <span class="kv-value">{{ row.value }}</span>
              </div>
            </div>
          </div>

          <div v-if="cancelNotice" class="notice">{{ cancelNotice }}</div>

          <h4>流程执行</h4>
          <div class="card">
            <div v-if="!steps.length" class="muted">流程配置为空或已停用</div>
            <div v-for="(step, i) in steps" :key="step.action" class="step-row">
              <div class="rail" :class="stepState(step)">
                <i class="rail-line top" :class="{ hidden: i === 0 }"></i>
                <i class="rail-dot"></i>
                <i class="rail-line bottom" :class="{ hidden: i === steps.length - 1 }"></i>
              </div>
              <div class="step-main">
                <div class="step-head">
                  <span
                    class="step-name"
                    :class="{ strong: stepState(step) === 'done' || stepState(step) === 'pending' }"
                  >
                    {{ step.actionName || step.action }}
                  </span>
                  <NTag size="small" :bordered="false" :type="stepTagType(step)">{{ stepStateLabel(step) }}</NTag>
                </div>
                <div class="muted">{{ stepTypeLabel(step.stepType) }} · {{ step.action }}</div>
                <div v-if="eventMeta(eventOf(step.action))" class="muted">
                  {{ eventMeta(eventOf(step.action)) }}
                </div>
                <div v-if="stepSheetRef(step)" class="row-actions">
                  <NButton
                    size="tiny"
                    text
                    type="primary"
                    @click="openSheetForStep(step)"
                  >
                    查看文书
                  </NButton>
                </div>
              </div>
            </div>
          </div>

          <h4>核对记录</h4>
          <div class="card">
            <div v-if="!checks.length" class="muted">暂无核对记录</div>
            <div v-for="(check, i) in checks" :key="check.id" class="row" :class="{ first: i === 0 }">
              <div class="step-head">
                <span class="step-name">{{ bloodCheckTypeLabel(check.checkType) }}</span>
                <NTag size="small" :bordered="false" :type="checkTagType(check)">
                  {{ bloodCheckStatusLabel(check.status) }}
                </NTag>
              </div>
              <div v-if="checkMeta(check)" class="muted">{{ checkMeta(check) }}</div>
            </div>
          </div>

          <template v-if="entries.length">
            <h4>独立入口</h4>
            <div class="card">
              <div v-for="(entry, i) in entries" :key="entry.action" class="row" :class="{ first: i === 0 }">
                <div class="step-head">
                  <span class="step-name">{{ entry.actionName || entry.action }}</span>
                  <NTag size="small" :bordered="false" :type="eventOf(entry.action) ? 'success' : 'default'">
                    {{ eventOf(entry.action) ? '已执行' : '未执行' }}
                  </NTag>
                </div>
                <div class="muted">独立入口 · {{ entry.action }}</div>
                <div v-if="entryMeta(entry)" class="muted">{{ entryMeta(entry) }}</div>
                <div v-if="entrySheetRef(entry)" class="row-actions">
                  <NButton
                    size="tiny"
                    text
                    type="primary"
                    @click="openSheetForEntry(entry)"
                  >
                    查看文书
                  </NButton>
                </div>
              </div>
            </div>
          </template>
        </NScrollbar>

        <p class="hint">只读视图；输血执行请在 PDA 上完成。</p>
      </template>
    </NSpin>

    <SheetRecordViewModal
      v-model:show="sheetShow"
      :sheet-code="sheetCode"
      :record-id="sheetRecordId"
      :cure-no="bag?.cureNo ?? ''"
      :ward-code="bag?.wardCode ?? props.detail?.transfusion.wardCode ?? null"
      :sheet-name="sheetName"
    />
  </NModal>
</template>

<style scoped src="./TransfusionDetailModal.css"></style>
