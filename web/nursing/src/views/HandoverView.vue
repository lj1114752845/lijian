<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, onUnmounted, ref, watch } from 'vue'
import {
  NEmpty,
  NInput,
  NModal,
  NSpin,
  useMessage,
} from 'naive-ui'
import {
  createHandShift,
  getHandShift,
} from '../api/handover'
import { ApiError } from '../api/http'
import { onRealtimeEvent } from '../api/realtime'
import { injectSession } from '../composables/useSession'
import { realtimeEventMatchesWard } from '../composables/useRealtimeReload'
import { useNurseLevelColors } from '../composables/useNurseLevelColors'
import { useRiskTagColors } from '../composables/useRiskTagColors'
import { useWorkingWard } from '../composables/useWorkingWard'
import { nurseLevelLabel, type HandShiftDetail } from '../types/handover'
import { useHandoverDraft } from './handover/useHandoverDraft'
import { useHandoverSave } from './handover/useHandoverSave'
import { useHandoverConfirm } from './handover/useHandoverConfirm'
import { useHandoverSubmit } from './handover/useHandoverSubmit'
import HandoverFocusPanel from './handover/HandoverFocusPanel.vue'
import HandoverPatientList from './handover/HandoverPatientList.vue'
import { useHandoverFocus } from './handover/useHandoverFocus'
import { useHandoverShifts } from './handover/useHandoverShifts'
import HandoverSummaryDrawer from './handover/HandoverSummaryDrawer.vue'
import HandoverToolbar from './handover/HandoverToolbar.vue'
import HandoverShiftStrip from './handover/HandoverShiftStrip.vue'
import HandoverDraftPane from './handover/HandoverDraftPane.vue'
import NurseLoading from '../components/NurseLoading.vue'

const message = useMessage()
const { session } = injectSession()
const { wardCode, wardMatchKeys, loadWards } = useWorkingWard()
const { resolveNurseLevelBg, resolveNurseLevelFg, resolveNurseLevelName } = useNurseLevelColors()
const { resolveRiskTagBg } = useRiskTagColors()
const currentUserName = computed(() => session.value?.user.name || '当前用户')
const canEditConfirmed = computed(() => {
  const u = session.value?.user
  if (!u) return false
  if (u.reserved) return true
  return Boolean(u.permissions?.includes('handover:edit-confirmed'))
})
const loading = ref(false)

const detail = ref<HandShiftDetail | null>(null)
const selectedPatientId = ref<number | null>(null)

/** 系统关注项（只读聚合）：见 ./handover/useHandoverFocus */
const {
  focus,
  loadingFocus,
  focusOpen,
  focusWindowText,
  focusGeneratedText,
  focusLevelColor,
  pickFocusPatient,
  loadFocus,
  onRefreshFocus,
} = useHandoverFocus({ detail, selectedPatientId })

/** 班次与模板（含列表加载）：见 ./handover/useHandoverShifts */
const {
  shiftDate,
  shiftType,
  shifts,
  shiftTypeOptions,
  sourceHint,
  shiftDisplayName,
  loadTemplates,
  loadShifts,
} = useHandoverShifts({
  wardCode,
  loading,
  detail,
  selectedPatientId,
  onShiftCleared: () => {
    focus.value = null
    resetBaselines()
  },
})

/** 草稿脏检查与必填校验：见 ./handover/useHandoverDraft */
const {
  summaryBaseline,
  patientBaseline,
  patientEditDraft,
  patientDraftKey,
  markEditClean,
  isEditDirty,
  resetBaselines,
  validateRequiredFields,
} = useHandoverDraft({ detail, selectedPatientId })

const showSummaryDrawer = ref(false)

const editable = computed(() => {
  const s = detail.value?.shift.status
  if (s === 'DRAFT') return true
  if (s === 'SUBMITTED' || s === 'ACCEPTED') return canEditConfirmed.value
  return false
})

/** 保存草稿：见 ./handover/useHandoverSave */
const { saveDraftChanges, onSaveConfirmed } = useHandoverSave({
  detail,
  editable,
  loading,
  shifts,
  patientBaseline,
  patientDraftKey,
  patientEditDraft,
  validateRequiredFields,
  markEditClean,
})

/** 确认弹窗与倒计时：见 ./handover/useHandoverConfirm */
const {
  showConfirm,
  confirmKind,
  confirmCountdown,
  confirmTitle,
  confirmFromName,
  confirmToName,
  confirmPositiveText,
  openConfirm,
  closeConfirm,
  clearConfirmTimer,
} = useHandoverConfirm({ detail, currentUserName })

/** 提交/接班/作废链：见 ./handover/useHandoverSubmit */
const { doConfirm, onCancel } = useHandoverSubmit({
  detail,
  loading,
  focus,
  selectedPatientId,
  confirmKind,
  confirmCountdown,
  saveDraftChanges,
  markEditClean,
  closeConfirm,
  resetBaselines,
  loadShifts,
  loadFocus,
})

const selectedPatient = computed(() =>
  detail.value?.patients.find((p) => p.id === selectedPatientId.value) ?? null,
)

/** 床卡风险标快照是 tag_name 逗号拼接 */
function riskTagList(raw: string): string[] {
  return (raw || '')
    .split(/[,，、]/)
    .map((s) => s.trim())
    .filter(Boolean)
}

/** 护理等级标识：沿用床卡元数据配色与短名（特/Ⅰ/Ⅱ/Ⅲ） */
function careBadgeStyle(code: string) {
  return {
    background: resolveNurseLevelBg(code),
    color: resolveNurseLevelFg(code),
  }
}

function careBadgeText(code: string): string {
  return resolveNurseLevelName(code) || nurseLevelLabel(code)
}

function riskChipStyle(tag: string) {
  return { background: resolveRiskTagBg(tag) }
}

async function openShift(id: number, opts?: { keepLocal?: boolean }) {
  const keepLocal = !!opts?.keepLocal
  const prevSel = selectedPatientId.value
  const localSummary =
    keepLocal && detail.value?.shift.id === id ? (detail.value.shift.summary ?? '') : null
  const localPatients =
    keepLocal && detail.value?.shift.id === id
      ? new Map(detail.value.patients.map((p) => [p.id, patientEditDraft(p)]))
      : null

  loading.value = true
  try {
    const remote = await getHandShift(id)
    if (localPatients) {
      if (localSummary != null) remote.shift.summary = localSummary
      for (const p of remote.patients) {
        const loc = localPatients.get(p.id)
        if (loc) Object.assign(p, loc)
      }
      detail.value = remote
      selectedPatientId.value =
        prevSel != null && remote.patients.some((p) => p.id === prevSel)
          ? prevSel
          : (remote.patients[0]?.id ?? null)
      // 保留 baseline，仍视为 dirty
    } else {
      detail.value = remote
      selectedPatientId.value = remote.patients[0]?.id ?? null
      markEditClean()
    }
    await loadFocus(remote.shift.id)
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '加载交班详情失败')
  } finally {
    loading.value = false
  }
}

async function onCreate() {
  if (!wardCode.value) {
    message.warning('请选择病区')
    return
  }
  if (!shiftType.value) {
    message.warning('请选择班次')
    return
  }
  loading.value = true
  try {
    detail.value = await createHandShift({
      wardCode: wardCode.value,
      shiftDate: shiftDate.value,
      shiftType: shiftType.value,
    })
    selectedPatientId.value = detail.value.patients[0]?.id ?? null
    markEditClean()
    await loadShifts()
    await loadFocus(detail.value.shift.id)
    message.success('已开本班交班')
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '开班失败')
  } finally {
    loading.value = false
  }
}

/** 汇总保存：综述 + 改动过的病人行；确认交班/接班时先走这里，失败则不提交 */
async function onSubmit() {
  if (!detail.value) return
  openConfirm('submit')
}

async function onAccept() {
  if (!detail.value) return
  openConfirm('accept')
}

onMounted(async () => {
  try {
    await loadWards()
    await loadTemplates(true)
    await loadShifts()
  } catch (e) {
    message.error(e instanceof ApiError ? e.message : '初始化失败')
  }
})

/** 病区跟顶栏走：顶栏切换后清当前编辑态并重拉班次（首挂载由 onMounted 初始化，不重复拉）。 */
async function onWardChanged() {
  detail.value = null
  selectedPatientId.value = null
  summaryBaseline.value = ''
  patientBaseline.value = {}
  focus.value = null
  await loadTemplates(true)
  await loadShifts()
}

watch(wardCode, (code, prev) => {
  if (!code || prev === undefined) return
  void onWardChanged()
})

watch(shiftDate, () => {
  void loadShifts()
})

const stopRealtime = onRealtimeEvent((e) => {
  if (e.type !== 'HANDOVER_CHANGED') return
  if (!realtimeEventMatchesWard(e.wardCode, wardMatchKeys.value)) return
  void (async () => {
    await loadShifts()
    const openId = detail.value?.shift.id
    if (openId == null) return
    if (e.shiftId != null && e.shiftId !== openId) return
    // 有未保存编辑：keepLocal（保留选中病人 + 本地可编辑字段）；否则整单重拉
    await openShift(openId, { keepLocal: isEditDirty() })
  })()
})
onUnmounted(() => stopRealtime())

onBeforeUnmount(() => {
  clearConfirmTimer()
})
</script>

<template>
  <div class="page page-fill hand-page">
    <HandoverToolbar
      :shift-date="shiftDate"
      :shift-type="shiftType"
      :shift-type-options="shiftTypeOptions"
      :source-hint="sourceHint"
      :loading="loading"
      @update:shift-date="(v) => (shiftDate = v || '')"
      @update:shift-type="(v) => (shiftType = v || '')"
      @create="onCreate"
    />

    <NSpin :show="loading" class="body-spin" :rotate="false" :size="72">
      <template #icon><NurseLoading :size="72" text="" bare /></template>
      <template #description>加载中…</template>
      <div class="hand-body">
        <HandoverShiftStrip
          :shifts="shifts"
          :active-id="detail?.shift.id"
          :shift-display-name="shiftDisplayName"
          @open="openShift"
        />

        <div class="workspace">
          <aside v-if="detail" class="patient-pane">
            <HandoverFocusPanel
              v-model:show="focusOpen"
              :detail="detail"
              :focus="focus"
              :loading-focus="loadingFocus"
              :focus-window-text="focusWindowText"
              :focus-generated-text="focusGeneratedText"
              :focus-level-color="focusLevelColor"
              :pick-focus-patient="pickFocusPatient"
              :on-refresh-focus="onRefreshFocus"
            />

            <HandoverPatientList
              :detail="detail"
              :selected-id="selectedPatientId"
              :care-badge-style="careBadgeStyle"
              :care-badge-text="careBadgeText"
              :risk-tag-list="riskTagList"
              :risk-chip-style="riskChipStyle"
              @update:selected-id="(v: number) => (selectedPatientId = v)"
            />
          </aside>

          <HandoverDraftPane
            v-if="detail"
            :detail="detail"
            :selected-patient="selectedPatient"
            :editable="editable"
            :loading="loading"
            :shift-display-name="shiftDisplayName"
            @open-summary="showSummaryDrawer = true"
            @submit="onSubmit"
            @accept="onAccept"
            @save-confirmed="onSaveConfirmed"
            @cancel="onCancel"
          />

          <NEmpty v-else class="detail-empty" description="选择顶部交班单，或开本班交班" />
        </div>
      </div>
    </NSpin>

    <NModal
      v-model:show="showConfirm"
      preset="dialog"
      :title="confirmTitle"
      :positive-text="confirmPositiveText"
      negative-text="取消"
      :positive-button-props="{ disabled: confirmCountdown > 0, loading }"
      :loading="loading"
      style="width: 420px"
      @positive-click="doConfirm"
      @negative-click="closeConfirm"
      @after-leave="clearConfirmTimer"
    >
      <div class="confirm-body">
        <p>请核对交、接班人后确认：</p>
        <p>
          <span class="label">交班人</span>
          <strong>{{ confirmFromName }}</strong>
        </p>
        <p>
          <span class="label">接班人</span>
          <strong>{{ confirmToName }}</strong>
        </p>
        <template v-if="confirmKind === 'submit' && detail">
          <p class="label-block">病区综述（随本次交班一并保存）</p>
          <NInput
            v-model:value="detail.shift.summary"
            type="textarea"
            :rows="4"
            :disabled="!editable"
            placeholder="全班总体情况：在院/重点病人、特殊事件、需接班关注事项…"
          />
        </template>
      </div>
    </NModal>

    <HandoverSummaryDrawer
      v-model:show="showSummaryDrawer"
      :detail="detail"
      :editable="editable"
      :loading="loading"
      @save-confirmed="onSaveConfirmed"
    />
  </div>
</template>

<style scoped>
.hand-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
  color: var(--color-text);
  font-size: 15px;
}

.confirm-body {
  color: var(--color-text);
  font-size: 15px;
  line-height: 1.7;
}

.confirm-body p {
  margin: 0 0 8px;
}

.confirm-body .label {
  display: inline-block;
  min-width: 4.5em;
  color: var(--color-text-secondary);
  margin-right: 8px;
}

.label-block {
  margin: 10px 0 6px;
  color: var(--color-text-secondary);
  font-size: 13px;
}

.body-spin {
  flex: 1;
  min-height: 0;
}

.body-spin :deep(.n-spin-content) {
  height: 100%;
  min-height: 0;
  display: flex;
}

.hand-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
  width: 100%;
}

.workspace {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 280px minmax(0, 1fr);
  gap: 12px;
  width: 100%;
}

.patient-pane {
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

.detail-empty {
  background: var(--color-surface);
  border-radius: 12px;
  display: grid;
  place-items: center;
  color: var(--color-text-secondary);
}
</style>
