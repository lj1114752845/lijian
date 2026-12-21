<script setup lang="ts">
import { computed, ref, shallowRef, watch } from 'vue'
import { NModal, NScrollbar, NSpin, useDialog, useMessage } from 'naive-ui'
import type { CeSheetFormHost } from '@sheet/ce-gui'
import { CeSheetForm } from '@sheet/ce-gui'
import '@sheet/ce-gui/style.css'
import type { RecordData, SheetConfigData } from '@sheet/core'
import { fillPlaceholders } from '@sheet/core'
import { getSheetLookupConfig } from '../api/lookup'
import { openSheetAssessment } from '../api/sheetAssessments'
import { listBedPatients } from '../api/bed'
import { normalizeCeDocument } from '../sheet/ceDocument'
import { CE_DEFAULT_PAGE_MARGINS, loadCePageMargins, withCePageMargins } from '../sheet/cePageOptions'
import {
  createNursingApiExecutor,
  createNursingServerSql,
  createNursingTableSheetDataSource,
} from '../sheet/hostAdapters'
import { injectSession } from '../composables/useSession'
import { useWorkingWard } from '../composables/useWorkingWard'
import { buildPatientExternalParams } from '../utils/sheetExternalParams'
import { assessmentToRecord } from '../views/record/useBedSheetRecordRows'
import NurseLoading from './NurseLoading.vue'

/** 已归档文书只读查看：按 recordId 回显，供床旁详情等入口复用。 */
const props = defineProps<{
  show: boolean
  sheetCode: string
  recordId: string
  cureNo: string
  wardCode?: string | null
  /** 步骤名兜底标题（配置未加载前） */
  sheetName?: string
}>()

const emit = defineEmits<{
  'update:show': [value: boolean]
}>()

const message = useMessage()
const dialog = useDialog()
const { session } = injectSession()
const { wardName } = useWorkingWard()

const loading = ref(false)
const error = ref('')
const formConfig = ref<SheetConfigData | null>(null)
const formRecord = ref<RecordData | null>(null)
const formDocument = shallowRef<unknown>({ main: [] })
const externalParams = ref<Record<string, unknown>>({})
const patientId = ref<string | undefined>(undefined)
const visitId = ref<string | undefined>(undefined)
const formKey = ref(0)

const operator = computed(() => ({
  code: session.value?.user.empNo || '',
  name: session.value?.user.name || '',
}))

const cePageMargins = ref<number[]>([...CE_DEFAULT_PAGE_MARGINS])
void loadCePageMargins().then((m) => {
  cePageMargins.value = m
})
const ceEditorOptions = computed(() => withCePageMargins(null, cePageMargins.value))

const title = computed(() => `文书查看 · ${formConfig.value?.name || props.sheetName || props.sheetCode}`)

const host: CeSheetFormHost = {
  confirm: (msg) =>
    new Promise((resolve) => {
      dialog.warning({
        title: '确认',
        content: msg,
        positiveText: '确定',
        negativeText: '取消',
        onPositiveClick: () => resolve(true),
        onNegativeClick: () => resolve(false),
        onClose: () => resolve(false),
      })
    }),
  api: createNursingApiExecutor((err) => {
    message.warning(`文书接口：${err}`)
  }),
  serverSql: createNursingServerSql((err) => {
    message.warning(`文书SQL：${err}`)
  }),
  tableSheet: createNursingTableSheetDataSource((err) => {
    message.warning(`子文书：${err}`)
  }),
}

let loadSeq = 0

function reset() {
  formConfig.value = null
  formRecord.value = null
  formDocument.value = { main: [] }
  externalParams.value = {}
  patientId.value = undefined
  visitId.value = undefined
  error.value = ''
}

async function load() {
  const seq = ++loadSeq
  const code = props.sheetCode.trim()
  const recordId = props.recordId.trim()
  const cureNo = props.cureNo.trim()
  if (!code || !recordId) {
    error.value = '缺少文书或记录标识'
    return
  }
  loading.value = true
  reset()
  try {
    // 病人仅用于 $Param 注入；不在床/取不到时退化为只有 CureNo
    const [cfg, opened, beds] = await Promise.all([
      getSheetLookupConfig(code),
      openSheetAssessment(recordId),
      cureNo
        ? listBedPatients(props.wardCode?.trim() || null, cureNo).catch(() => [])
        : Promise.resolve([]),
    ])
    if (seq !== loadSeq) return
    const patient = beds.find((b) => (b.cureNo ?? '').trim() === cureNo) ?? null
    const params = buildPatientExternalParams(patient ?? { cureNo }, operator.value, wardName.value)
    formConfig.value = cfg as unknown as SheetConfigData
    formRecord.value = assessmentToRecord(opened)
    formDocument.value = fillPlaceholders(normalizeCeDocument(cfg.ceDocument), {
      ...params,
      SheetName: cfg.name || '',
    })
    externalParams.value = params
    patientId.value = (patient?.patientId || opened.patientId || '').trim() || undefined
    visitId.value = (patient?.id || opened.visitId || '').trim() || undefined
    formKey.value += 1
  } catch (e) {
    if (seq !== loadSeq) return
    error.value = e instanceof Error ? e.message : '加载文书失败'
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

watch(
  () => [props.show, props.sheetCode, props.recordId] as const,
  ([show]) => {
    if (show) {
      void load()
    } else {
      loadSeq += 1
      reset()
    }
  },
  { immediate: true },
)
</script>

<template>
  <NModal
    :show="props.show"
    preset="card"
    class="sheet-record-view-modal"
    :title="title"
    style="width: min(96vw, 1180px)"
    :bordered="false"
    :segmented="{ content: true }"
    display-directive="if"
    :content-style="{ padding: '0', background: 'var(--color-page)' }"
    @update:show="emit('update:show', $event)"
  >
    <NSpin :show="loading" class="sheet-view-spin" :rotate="false" :size="72">
      <template #icon><NurseLoading :size="72" text="" bare /></template>
      <template #description>加载中…</template>
      <div v-if="error" class="sheet-view-error">{{ error }}</div>
      <NScrollbar
        v-else
        class="sheet-view-scroll"
        x-scrollable
        trigger="hover"
        :style="{ height: 'calc(88vh - 64px)', maxHeight: 'calc(88vh - 64px)' }"
      >
        <div class="sheet-view-inner">
          <CeSheetForm
            v-if="formConfig && !loading"
            :key="`sheet-view-${formKey}-${props.recordId}`"
            :config="formConfig"
            :document="formDocument"
            :record="formRecord ?? undefined"
            :patient-id="patientId"
            :visit-id="visitId"
            :operator="operator"
            :external-params="externalParams"
            :host="host"
            :editor-options="ceEditorOptions"
            interaction-mode="disabled"
          />
        </div>
      </NScrollbar>
    </NSpin>
  </NModal>
</template>

<style scoped>
/* NScrollbar/NSpin 根节点不带本组件 data-v，scoped 选择器命中不到，高度与背景走内联/content-style */
.sheet-view-inner {
  padding: 16px 12px 24px;
  display: flex;
  justify-content: center;
  align-items: flex-start;
  width: max-content;
  min-width: 100%;
  box-sizing: border-box;
  background: var(--color-page);
}

.sheet-view-inner :deep(.sheet-ce-shell__paper) {
  box-shadow: 0 1px 6px rgba(15, 40, 60, 0.14);
}

/* 只读：纸面不参与点选，避免 canvas 吞滚轮 */
.sheet-view-inner :deep(canvas) {
  pointer-events: none;
}

.sheet-view-error {
  padding: 32px 0;
  text-align: center;
  color: rgb(var(--color-error-rgb));
  font-size: 13px;
}
</style>

<style>
.sheet-record-view-modal.n-card,
.n-modal .sheet-record-view-modal {
  max-height: 90vh !important;
  overflow: hidden !important;
}

.sheet-record-view-modal .n-card__content {
  overflow: hidden !important;
  padding: 0 !important;
}
</style>
