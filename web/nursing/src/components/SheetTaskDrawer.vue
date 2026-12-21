<script setup lang="ts">
import { computed, onErrorCaptured, ref, shallowRef, watch } from 'vue'
import {
  NButton,
  NDrawer,
  NDrawerContent,
  NEmpty,
  NSpace,
  NSpin,
  NTag,
  useDialog,
  useMessage,
} from 'naive-ui'
import type { RecordData, SheetConfigData, SheetInteractionMode } from '@sheet/core'
import { configHasWeightedScores, fillPlaceholders } from '@sheet/core'
import { CeSheetForm } from '@sheet/ce-gui'
import type { CeSheetFormHost } from '@sheet/ce-gui'
import '@sheet/ce-gui/style.css'
import { getSheetLookupConfig } from '../api/lookup'
import {
  openSheetAssessment,
  submitSheetAssessment,
  type SheetAssessmentChildRecord,
} from '../api/sheetAssessments'
import type { NurseTaskItem } from '../api/nurseTasks'
import {
  createNursingApiExecutor,
  createNursingServerSql,
  createNursingTableSheetDataSource,
} from '../sheet/hostAdapters'
import { normalizeCeDocument } from '../sheet/ceDocument'
import { CE_DEFAULT_PAGE_MARGINS, loadCePageMargins, withCePageMargins } from '../sheet/cePageOptions'
import { injectSession } from '../composables/useSession'
import { useWorkingWard } from '../composables/useWorkingWard'
import type { BedPatient } from '../types/bed'
import { buildPatientExternalParams, mergeTaskPayloadParams } from '../utils/sheetExternalParams'
import NurseLoading from '../components/NurseLoading.vue'

const props = defineProps<{
  show: boolean
  task: NurseTaskItem | null
  patient: BedPatient | null
  /** false：归档后不绑定本条护理任务完成（默认绑定） */
  linkNurseTask?: boolean
}>()

const emit = defineEmits<{
  'update:show': [boolean]
  done: [payload?: { recordId: string }]
}>()

const message = useMessage()
const dialog = useDialog()
const { session } = injectSession()
const { wardName } = useWorkingWard()

const loading = ref(false)
const saving = ref(false)
const formConfig = ref<SheetConfigData | null>(null)
const formDocument = shallowRef<unknown>({ main: [] })
const formRecord = ref<RecordData | null>(null)
const formKey = ref(0)
const formRenderError = ref('')
const activeRecordId = ref<string | null>(null)
const interactionMode = ref<SheetInteractionMode>('edit')
const liveScore = ref<number | null>(null)
/** 模板是否带计分项：看 option.weightedScore（见 @sheet/core configHasWeightedScores） */
const sheetHasScores = computed(() => configHasWeightedScores(formConfig.value))

const formRef = ref<{
  engine?: {
    exportJSON: (options?: { changedOnly?: boolean }) => RecordData
    clearChanged?: () => void
    validateAll?: () => Promise<{ valid: boolean; errors: Record<string, string[]> }>
  }
  exportJSON?: (options?: { changedOnly?: boolean }) => Promise<RecordData>
  validateAll?: () => Promise<{ valid: boolean; errors: Record<string, string[]> }>
  clearChanged?: () => void
} | null>(null)

const operator = computed(() => ({
  code: session.value?.user.empNo || '',
  name: session.value?.user.name || '',
}))

const sheetCode = computed(() => (props.task?.sheetCode ?? '').trim())

const title = computed(() => {
  const name = formConfig.value?.name?.trim()
  return name || props.task?.title || sheetCode.value || '填写文书'
})

const externalParams = computed(() => {
  const base = buildPatientExternalParams(
    props.patient ?? {
      cureNo: props.task?.cureNo,
      patientId: props.task?.patientId,
      name: props.task?.patientName,
      bedNo: props.task?.bedNo,
    },
    operator.value,
    wardName.value,
  )
  return mergeTaskPayloadParams(base, props.task?.payload ?? null)
})

/** 填写态版式：规范化 + 展开页眉里的 `{{Param}}`，护士看到真实值而非占位符原文 */
function composeFormDocument(raw: unknown, sheetName: string): unknown {
  return fillPlaceholders(normalizeCeDocument(raw), {
    ...externalParams.value,
    SheetName: sheetName || '',
  })
}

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

const cePageMargins = ref<number[]>([...CE_DEFAULT_PAGE_MARGINS])
const ceEditorOptions = computed(() => withCePageMargins(null, cePageMargins.value))
void loadCePageMargins().then((m) => {
  cePageMargins.value = m
})

onErrorCaptured((err) => {
  formRenderError.value = err instanceof Error ? err.message : '表单渲染失败'
  return false
})

function close() {
  emit('update:show', false)
}

function resetEditor() {
  formConfig.value = null
  formDocument.value = { main: [] }
  formRecord.value = null
  formKey.value += 1
  formRenderError.value = ''
  activeRecordId.value = null
    interactionMode.value = 'edit'
  liveScore.value = null
}

function sheetRecordIdFromTask(): string | null {
  const raw = props.task?.payload?.sheetRecordId
  const id = String(raw ?? '').trim()
  return id || null
}

function assessmentToRecord(data: Awaited<ReturnType<typeof openSheetAssessment>>): RecordData {
  const details: RecordData['details'] = {}
  for (const [key, cell] of Object.entries(data.details || {})) {
    details[key] = {
      value: cell.value ?? null,
      text: cell.text ?? null,
      additionalText: cell.additionalText,
      score: cell.score,
      mappingCode: cell.mappingCode,
    }
  }
  return {
    record: {
      id: data.id as unknown as number,
      sheetCode: data.sheetCode,
      patientId: data.patientId,
      visitId: data.visitId,
      recordTime: data.recordTime,
      submitTime: data.submitTime,
      score: data.score,
      status: data.status,
    },
    details,
  }
}

// 07b-H1：切换任务竞态守卫——过期加载响应一律丢弃，避免把 A 任务文书归档到 B 任务
let loadSeq = 0

async function loadSheet() {
  const seq = ++loadSeq
  const code = sheetCode.value
  if (!code) {
    message.warning('任务未指定文书编码')
    return
  }
  loading.value = true
  resetEditor()
  try {
    const cfg = await getSheetLookupConfig(code)
    if (seq !== loadSeq) return
    formConfig.value = cfg as unknown as SheetConfigData
    formDocument.value = composeFormDocument(cfg.ceDocument, cfg.name)
        liveScore.value = 0
    const draftId = sheetRecordIdFromTask()
    if (draftId) {
      const opened = await openSheetAssessment(draftId)
      if (seq !== loadSeq) return
      activeRecordId.value = opened.id
      formRecord.value = assessmentToRecord(opened)
      liveScore.value = opened.score ?? 0
      if (opened.status === 2) interactionMode.value = 'disabled'
    }
    formKey.value += 1
  } catch (e) {
    if (seq !== loadSeq) return
    message.error(e instanceof Error ? e.message : '加载文书失败')
    close()
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

watch(
  () => [props.show, props.task?.id] as const,
  ([show]) => {
    if (show && props.task) void loadSheet()
    if (!show) {
      loadSeq++
      resetEditor()
    }
  },
)

async function exportPayload(): Promise<RecordData | null> {
  // Form API 契约：禁止 engine.exportJSON 回退
  const api = formRef.value
  if (!api?.exportJSON) return null
  return await api.exportJSON({ changedOnly: true })
}

function markPersisted() {
  formRef.value?.clearChanged?.()
  formRef.value?.engine?.clearChanged?.()
}

function toDetails(data: RecordData) {
  const details: Record<
    string,
    { value?: string | null; text?: string | null; additionalText?: string | null; score?: number | null; mappingCode?: string | null }
  > = {}
  for (const [code, cell] of Object.entries(data.details || {})) {
    details[code] = {
      value: cell.value ?? null,
      text: cell.text ?? null,
      additionalText: cell.additionalText ?? null,
      score: cell.score ?? null,
      mappingCode: cell.mappingCode ?? null,
    }
  }
  return details
}

function toSubSheets(data: RecordData): Record<string, SheetAssessmentChildRecord[]> | undefined {
  const subs = data.subSheets
  if (!subs) return undefined
  const out: Record<string, SheetAssessmentChildRecord[]> = {}
  for (const [itemCode, rows] of Object.entries(subs)) {
    const list: SheetAssessmentChildRecord[] = []
    for (const row of rows ?? []) {
      const id = String(row.record?.id ?? '').trim()
      const sheetCode = String(row.record?.sheetCode ?? '').trim()
      if (!id || !sheetCode) continue
      list.push({
        id,
        sheetCode,
        score: row.record?.score ?? null,
        details: toDetails(row),
        detailsMerge: false,
      })
    }
    if (list.length) out[itemCode] = list
  }
  return Object.keys(out).length ? out : undefined
}

async function ensureValid(): Promise<boolean> {
  // 必须用 Form.validateAll（含 TableSheet 表内列必填）；禁止回退 engine.validateAll
  const validate = formRef.value?.validateAll
  if (!validate) {
    message.warning('文书未就绪，无法校验必填项')
    return false
  }
  const result = await validate()
  if (result.valid) return true
  const first = Object.values(result.errors).flat().find((m) => m.trim().length > 0)
  message.warning(first || '请填写必填项')
  return false
}

async function saveArchive() {
  if (!formConfig.value || !props.task) {
    message.warning('文书未就绪')
    return
  }
  const patientId = (props.patient?.patientId || props.task.patientId || '').trim()
  const cureNo = (props.patient?.cureNo || props.task.cureNo || '').trim()
  if (!patientId || !cureNo) {
    message.warning('缺少病人信息')
    return
  }
  if (!(await ensureValid())) return
  const data = await exportPayload()
  if (!data) {
    message.warning('无法导出表单')
    return
  }
  saving.value = true
  try {
    const linkTask = props.linkNurseTask !== false
    const saved = await submitSheetAssessment({
      id: activeRecordId.value,
      sheetCode: sheetCode.value || formConfig.value.code,
      patientId,
      cureNo,
      visitId: props.patient?.id || props.task.visitId || null,
      score: data.record.score ?? null,
      details: toDetails(data),
      detailsMerge: Boolean(activeRecordId.value),
      nurseTaskId: linkTask ? props.task.id : null,
      subSheets: toSubSheets(data),
    })
    message.success(linkTask ? '已归档并完成任务' : '文书已归档')
    markPersisted()
    emit('done', { recordId: saved.id })
    close()
  } catch (e) {
    message.error(e instanceof Error ? e.message : '归档失败')
  } finally {
    saving.value = false
  }
}

function onScoreChange(score: number | null) {
  liveScore.value = score == null || Number.isNaN(Number(score)) ? null : Number(score)
}
</script>

<template>
  <NDrawer
    :show="show"
    placement="right"
    :width="'min(960px, 96vw)'"
    @update:show="(v) => emit('update:show', v)"
  >
    <NDrawerContent closable :native-scrollbar="false">
      <template #header>
        <div class="drawer-header">
          <span>{{ title }}</span>
          <NTag v-if="sheetHasScores && liveScore != null" size="small" type="error" :bordered="false">
            总分 {{ liveScore }}
          </NTag>
        </div>
      </template>

      <div class="drawer-body">
        <NSpin :show="loading" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
          <div v-if="formRenderError" class="form-error">表单渲染失败：{{ formRenderError }}</div>
          <CeSheetForm
            v-if="formConfig"
            :key="`${formKey}:${formConfig.code}`"
            ref="formRef"
            :config="formConfig"
            :document="formDocument"
            :record="formRecord ?? undefined"
            :patient-id="(patient?.patientId || task?.patientId || null)"
            :visit-id="(patient?.id || task?.visitId || null)"
            :operator="operator"
            :external-params="externalParams"
            :host="host"
            :editor-options="ceEditorOptions"
            :interaction-mode="interactionMode"
            @score-change="onScoreChange"
          />
          <NEmpty v-else-if="!loading" description="无法打开文书" />
        </NSpin>
      </div>

      <template #footer>
        <NSpace justify="end">
          <NButton
            type="primary"
            :disabled="!formConfig || loading || saving"
            :loading="saving"
            @click="saveArchive"
          >
            归档
          </NButton>
        </NSpace>
      </template>
    </NDrawerContent>
  </NDrawer>
</template>

<style scoped>
.drawer-header {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.drawer-body {
  min-height: 320px;
  padding: 12px 8px 8px;
  background: var(--color-page);
  display: flex;
  flex-direction: column;
  align-items: center;
}

.drawer-body :deep(.sheet-ce-shell),
.drawer-body :deep(.sheet-ce-shell__paper),
.drawer-body :deep(.sheet-ce-shell__editor-host) {
  width: max-content;
  max-width: none;
}

.drawer-body :deep(.sheet-ce-shell__editor-host canvas) {
  max-width: none !important;
}

.form-error {
  color: var(--color-error);
  margin-bottom: 12px;
  font-size: 13px;
}
</style>
