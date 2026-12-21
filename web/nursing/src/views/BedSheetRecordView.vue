<script setup lang="ts">
import {
  computed,
  inject,
  onMounted,
  onUnmounted,
  ref,
  shallowRef,
  watch,
  type Ref,
} from 'vue'
import { useRoute } from 'vue-router'
import {
  NButton,
  NDatePicker,
  NEmpty,
  NIcon,
  NSelect,
  NSpace,
  NSpin,
  NTag,
  useDialog,
  useMessage,
} from 'naive-ui'
import { MicOutline } from '@vicons/ionicons5'
import type { CeSheetFormHost } from '@sheet/ce-gui'
import type { RecordData, SheetConfigData } from '@sheet/core'
import { resolveRecordCeDocumentForDesigner } from '../sheet/recordCePreview'
import { SheetTable } from '@sheet/dom-gui'
import type { SheetTableHost, SheetTableTheme } from '@sheet/dom-gui'
import '@sheet/dom-gui/style.css'
import { listSheetLookups, getSheetLookupConfig } from '../api/lookup'
import { onRealtimeEvent } from '../api/realtime'
import { createNursingApiExecutor, createNursingServerSql } from '../sheet/hostAdapters'
import { injectSession } from '../composables/useSession'
import { useWorkingWard } from '../composables/useWorkingWard'
import { useDirtyLeaveGuard } from '../composables/useDirtyLeaveGuard'
import { isWavRecorderSupported } from '../composables/useWavRecorder'
import { buildPatientExternalParams } from '../utils/sheetExternalParams'
import type { SheetEditorIdentity } from '../sheet/editorIdentity'
import type { BedPatient } from '../types/bed'
import NurseLoading from '../components/NurseLoading.vue'
import VoiceInputModal from '../components/voice/VoiceInputModal.vue'
import { prepareSheetVoiceInput } from '../components/voice/sheetVoiceFields'
import type {
  SheetVoiceField,
  SheetVoiceReviewRow,
} from '../components/voice/sheetVoiceFields'
import RecordPreviewModal from './record/RecordPreviewModal.vue'
import { useBedSheetRecordRows } from './record/useBedSheetRecordRows'

const props = withDefaults(
  defineProps<{
    /** 主页病区记录等嵌入时传入；优先于临床 inject / 路由 */
    patient?: BedPatient | null
    emptyHint?: string
  }>(),
  {
    patient: undefined,
    emptyHint: '请从床位卡进入并选择病人',
  },
)

const route = useRoute()
const message = useMessage()
const dialog = useDialog()
const { session } = injectSession()
const { wardName } = useWorkingWard()

const clinicalPatient = inject<Ref<BedPatient | null>>('clinicalPatient', ref(null))

const activePatient = computed(
  () => props.patient ?? clinicalPatient.value ?? null,
)

const cureNo = computed(() =>
  String(activePatient.value?.cureNo ?? route.query.cureNo ?? '').trim(),
)
const patientId = computed(() => (activePatient.value?.patientId ?? '').trim())
const visitId = computed(() => (activePatient.value?.id ?? '').trim())

const operator = computed(() => ({
  code: session.value?.user.empNo || '',
  name: session.value?.user.name || '',
}))

/** 注入文书 $Param：与评估页同构 */
const externalParams = computed(() =>
  buildPatientExternalParams(activePatient.value, operator.value, wardName.value),
)

/** 表格打开时冻结病人身份；取消外部切人时旧行与 CE 参数继续使用该快照。 */
const editorIdentity = shallowRef<SheetEditorIdentity | null>(null)
const editorPatientId = computed(() => editorIdentity.value?.patientId ?? '')
const editorVisitId = computed(() => editorIdentity.value?.visitId ?? '')
const editorExternalParams = computed<Record<string, unknown>>(
  () => editorIdentity.value?.externalParams ?? {},
)

const host: SheetTableHost = {
  confirm: (msg: string) =>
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
}

/** CE 预览只读宿主（与录入表共用 API/SQL） */
const previewHost: CeSheetFormHost = {
  confirm: host.confirm,
  api: host.api,
  serverSql: host.serverSql,
}

const sheetTheme: SheetTableTheme = {
  text: 'var(--color-text)',
  textSecondary: 'var(--color-text-secondary)',
  textMuted: 'var(--color-text-muted)',
  danger: 'var(--color-error)',
  surface: 'transparent',
  card: 'var(--color-surface)',
  border: 'var(--color-border)',
}

const sheetOptions = ref<{ label: string; value: string }[]>([])
const selectedSheetCode = ref('')
const formConfig = ref<SheetConfigData | null>(null)
const tableRows = ref<RecordData[]>([])
const tableKey = ref(0)
const loading = ref(false)
const saving = ref(false)
const recordCeBase = shallowRef<unknown>(null)
const rangeMs = ref<[number, number] | null>(null)

const tableRef = ref<{
  addRow: (record?: RecordData | null) => Promise<RecordData>
  removeRow: (rowKeyOrIndex: string | number) => void
  exportRows: (options?: { changedOnly?: boolean }) => RecordData[]
  validateAll: () => Promise<boolean>
  tableRows: Array<{
    key: string
    engine: {
      clearChanged: () => void
      exportJSON: (options?: { changedOnly?: boolean }) => RecordData
      saveDraft?: () => void
      getSheet?: () => { record: { id: number | null; status: 0 | 1 | 2 } } | null
      setFieldValue: (
        fieldCode: string,
        value: string | null,
        text?: string | null,
        additionalText?: string | null,
      ) => Promise<void>
      getFieldState: (fieldCode: string) => {
        data: {
          value: unknown
          text?: unknown
        }
        ui: {
          visible: 0 | 1
          isReadonly: 0 | 1
          disabled: 0 | 1
        }
      }
    }
    status: 0 | 1 | 2
  }>
} | null>(null)

const previewModalRef = ref<{ openRecordPreview: () => Promise<void>; bumpPreviewKey: () => void } | null>(
  null,
)

const {
  queryRecords,
  resetEditor,
  hasUnsavedRows,
  onAddRow,
  onCloneRow,
  onRemoveRow,
  onSave,
} = useBedSheetRecordRows({
  tableRef,
  formConfig,
  tableRows,
  tableKey,
  recordCeBase,
  selectedSheetCode,
  patientId,
  cureNo,
  visitId,
  externalParams,
  editorIdentity,
  rangeMs,
  loading,
  saving,
  onPreviewKeyBump: () => previewModalRef.value?.bumpPreviewKey(),
})

const voiceSupported = isWavRecorderSupported()
const voiceShow = ref(false)
const voiceFields = ref<SheetVoiceField[]>([])
const voiceCurrentValues = ref<Record<string, string>>({})
const voiceRowKey = ref<string | null>(null)
const voiceRowLabel = ref('')
const voiceApplying = ref(false)
const voiceBusy = computed(() => voiceShow.value || voiceApplying.value)

function findRow(rowKey: string) {
  return tableRef.value?.tableRows.find((row) => row.key === rowKey) ?? null
}

function isUnsavedRow(row: { status: 0 | 1 | 2; engine: { getSheet?: () => { record: { id: number | null; status: 0 | 1 | 2 } } | null } }): boolean {
  if (row.status !== 0) return false
  const record = row.engine.getSheet?.()?.record
  return record ? record.id == null : true
}

function voicePayloadFor(rowKey: string) {
  const config = formConfig.value
  const row = findRow(rowKey)
  if (!config || !row) return null
  return prepareSheetVoiceInput(config, row.engine)
}

function canUseVoice(rowKey: string): boolean {
  if (!voiceSupported) return false
  const row = findRow(rowKey)
  if (!row || !isUnsavedRow(row)) return false
  const payload = voicePayloadFor(rowKey)
  return !!payload && payload.fields.length > 0
}

function clearVoice() {
  voiceShow.value = false
  voiceFields.value = []
  voiceCurrentValues.value = {}
  voiceRowKey.value = null
  voiceRowLabel.value = ''
}

async function openVoice(rowKey: string) {
  if (voiceBusy.value) {
    message.warning('请先完成当前语音录入')
    return
  }
  const row = findRow(rowKey)
  if (!row || !isUnsavedRow(row)) {
    message.warning('仅未保存的新行支持语音录入')
    return
  }
  if (!voiceSupported) {
    message.warning('当前访问方式不支持录音，请使用 HTTPS 或 localhost')
    return
  }
  const payload = voicePayloadFor(rowKey)
  if (!payload?.fields.length) {
    message.warning('当前行没有可语音录入的项')
    return
  }
  const index = tableRef.value?.tableRows.findIndex((item) => item.key === rowKey) ?? -1
  voiceFields.value = payload.fields
  voiceCurrentValues.value = payload.currentValues
  voiceRowKey.value = rowKey
  voiceRowLabel.value = index >= 0 ? `第 ${index + 1} 行` : ''
  voiceShow.value = true
}

function onVoiceCancel() {
  clearVoice()
}

async function onVoiceConfirm(rows: SheetVoiceReviewRow[]) {
  const targetKey = voiceRowKey.value
  const row = targetKey ? findRow(targetKey) : null
  if (!targetKey || !row) {
    message.warning('目标行已不存在')
    clearVoice()
    return
  }
  if (!isUnsavedRow(row)) {
    message.warning('该行已保存，不能再回填')
    clearVoice()
    return
  }
  voiceApplying.value = true
  try {
    // 与 SheetTable 人工输入共用 engine.setFieldValue：onFieldChange、校验、评分、triggerFields 脚本都会执行
    for (const item of rows) {
      await row.engine.setFieldValue(item.code, item.value)
    }
    message.success(`已回填 ${rows.length} 项`)
    clearVoice()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '回填失败')
  } finally {
    voiceApplying.value = false
  }
}

watch(tableKey, () => {
  if (voiceShow.value) clearVoice()
})

useDirtyLeaveGuard({
  dirty: () => hasUnsavedRows() || voiceBusy.value,
  confirm: host.confirm,
})

/** 覆盖未保存行前先确认；无草稿直接放行 */
async function confirmDiscardRows(): Promise<boolean> {
  if (!hasUnsavedRows()) return true
  return host.confirm('存在未保存的记录行，继续操作将丢弃这些内容。是否继续？')
}

async function onQueryClick() {
  if (voiceBusy.value) {
    message.warning('请先完成或取消语音录入')
    return
  }
  if (!(await confirmDiscardRows())) return
  await queryRecords()
}

async function onSaveClick() {
  if (voiceBusy.value) {
    message.warning('请先完成或取消语音录入')
    return
  }
  await onSave()
}

function startOfDay(d: Date): Date {
  const x = new Date(d)
  x.setHours(0, 0, 0, 0)
  return x
}

function endOfDay(d: Date): Date {
  const x = new Date(d)
  x.setHours(23, 59, 59, 999)
  return x
}

function setRecentDays(days: number) {
  const to = endOfDay(new Date())
  const from = startOfDay(new Date())
  from.setDate(from.getDate() - (days - 1))
  rangeMs.value = [from.getTime(), to.getTime()]
}

async function loadSheetCatalog() {
  try {
    const sheets = await listSheetLookups('RECORD')
    const recordSheets = [...sheets].sort(
      (a, b) => a.name.localeCompare(b.name, 'zh-CN') || a.code.localeCompare(b.code),
    )
    sheetOptions.value = recordSheets.map((s) => ({
      label: s.name || s.code,
      value: s.code,
    }))
    if (!selectedSheetCode.value && recordSheets.length) {
      const prefer = recordSheets.find((s) => s.code === 'NURSE_RECORD') ?? recordSheets[0]
      selectedSheetCode.value = prefer.code
    }
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载记录文书失败')
  }
}

async function loadSheetConfig() {
  const code = selectedSheetCode.value.trim()
  if (!code) {
    formConfig.value = null
    recordCeBase.value = null
    return
  }
  loading.value = true
  tableRows.value = []
  try {
    const cfg = await getSheetLookupConfig(code)
    if (!cfg?.items?.length) {
      message.error('文书模板无表单项')
      formConfig.value = null
      recordCeBase.value = null
      tableKey.value += 1
      previewModalRef.value?.bumpPreviewKey()
      return
    }
    formConfig.value = cfg as unknown as SheetConfigData
    recordCeBase.value = resolveRecordCeDocumentForDesigner(
      cfg.recordCeDocument,
      cfg.name,
      cfg.items,
    )
    tableKey.value += 1
    previewModalRef.value?.bumpPreviewKey()
  } catch (e) {
    formConfig.value = null
    recordCeBase.value = null
    tableKey.value += 1
    previewModalRef.value?.bumpPreviewKey()
    message.error(e instanceof Error ? e.message : '加载文书配置失败')
  } finally {
    loading.value = false
  }
}

function openRecordPreview() {
  if (!editorIdentity.value) {
    message.warning('请先选择病人并查询记录')
    return
  }
  void previewModalRef.value?.openRecordPreview()
}

watch([patientId, visitId, cureNo], async (_next, prev) => {
  if (
    _next[0] === prev[0] &&
    _next[1] === prev[1] &&
    _next[2] === prev[2]
  ) {
    return
  }
  // 病人切换来自外部选择，无法回滚触发源：取消时保留当前行与身份快照（keepLocal）
  if (!(await confirmDiscardRows())) return
  clearVoice()
  resetEditor()
  if (cureNo.value && selectedSheetCode.value) void queryRecords({ silent: true })
})

/** 回滚选择器会再触发一次 watch，用标志吞掉，避免二次弹确认 */
let revertingSheetCode = false
watch(selectedSheetCode, async (code, prev) => {
  if (revertingSheetCode) {
    revertingSheetCode = false
    return
  }
  if (!(await confirmDiscardRows())) {
    revertingSheetCode = true
    selectedSheetCode.value = prev ?? ''
    return
  }
  clearVoice()
  resetEditor()
  if (!code?.trim()) {
    formConfig.value = null
    recordCeBase.value = null
    return
  }
  formConfig.value = null
  recordCeBase.value = null
  if (cureNo.value) {
    void queryRecords({ silent: true })
    return
  }
  void loadSheetConfig()
})

let revertingRange = false
watch(rangeMs, async (_next, prev) => {
  if (revertingRange) {
    revertingRange = false
    return
  }
  if (!(await confirmDiscardRows())) {
    revertingRange = true
    rangeMs.value = prev ?? null
    return
  }
  clearVoice()
  if (cureNo.value && selectedSheetCode.value) void queryRecords({ silent: true })
})

onMounted(async () => {
  setRecentDays(3)
  await loadSheetCatalog()
})

const stopRealtime = onRealtimeEvent((e) => {
  if (e.type !== 'ASSESS_CHANGED') return
  if (!cureNo.value || !selectedSheetCode.value) return
  const evCure = (e.cureNo ?? '').trim()
  if (evCure && evCure.toUpperCase() !== cureNo.value.toUpperCase()) return
  // 有未保存草稿或正在语音录入时静默跳过覆盖，待用户主动查询/切换时再处理
  if (hasUnsavedRows() || voiceBusy.value) return
  void queryRecords({ silent: true })
})
onUnmounted(() => stopRealtime())
</script>

<template>
  <div class="record-root">
    <div class="toolbar">
      <NSpace align="center" :wrap="true" :size="8">
        <NSelect
          v-model:value="selectedSheetCode"
          :options="sheetOptions"
          placeholder="选择记录文书"
          style="width: 200px"
          filterable
          :disabled="loading || saving || voiceBusy"
        />
        <NDatePicker
          v-model:value="rangeMs"
          type="daterange"
          clearable
          style="width: 260px"
          :disabled="loading || saving || voiceBusy"
        />
        <NButton size="small" quaternary :disabled="voiceBusy" @click="setRecentDays(3)">最近三天</NButton>
        <NButton
          type="primary"
          :loading="loading"
          :disabled="!selectedSheetCode || voiceBusy"
          @click="onQueryClick"
        >
          查询
        </NButton>
        <NButton
          :disabled="!editorIdentity || !formConfig || loading || saving || voiceBusy"
          @click="onAddRow"
        >
          新增
        </NButton>
        <NButton
          type="primary"
          :loading="saving"
          :disabled="!editorIdentity || !formConfig || loading || voiceBusy"
          @click="onSaveClick"
        >
          保存归档
        </NButton>
        <NButton
          :disabled="!editorIdentity || !formConfig || loading || voiceBusy"
          @click="openRecordPreview"
        >
          预览
        </NButton>
      </NSpace>
    </div>

    <div class="body">
      <NEmpty v-if="!cureNo && !editorIdentity" :description="emptyHint" />
      <NEmpty v-else-if="!sheetOptions.length && !loading" description="暂无 RECORD 分类文书，请先在文书管理启用" />
      <NSpin v-else :show="loading" class="record-spin" :rotate="false" :size="72">
        <template #icon><NurseLoading :size="72" text="" bare /></template>
        <template #description>加载中…</template>
        <div v-if="formConfig" class="table-host">
          <SheetTable
            :key="tableKey"
            ref="tableRef"
            :config="formConfig"
            :rows="tableRows"
            :external-params="editorExternalParams"
            :patient-id="editorPatientId"
            :visit-id="editorVisitId || undefined"
            :operator="operator"
            :host="host"
            :theme="sheetTheme"
            interaction-mode="edit"
          >
            <template #append-header>操作</template>
            <template #append="{ rowKey, status, record }">
              <div class="row-ops">
                <NTag v-if="status === 2" size="small" type="success">已归档</NTag>
                <NTag v-else-if="status === 1" size="small" type="warning">草稿</NTag>
                <NTag v-else size="small">未存</NTag>
                <NButton
                  v-if="status === 0 && (record.record.id == null || String(record.record.id) === '')"
                  text
                  size="tiny"
                  :type="voiceSupported && canUseVoice(rowKey) ? 'primary' : 'default'"
                  :disabled="saving || voiceBusy"
                  :title="
                    !voiceSupported
                      ? '当前访问方式不支持录音，请使用 HTTPS 或 localhost'
                      : canUseVoice(rowKey)
                        ? '语音录入'
                        : '当前行没有可语音抽取的数字项'
                  "
                  @click="openVoice(rowKey)"
                >
                  <template #icon>
                    <NIcon :component="MicOutline" />
                  </template>
                </NButton>
                <NButton text size="tiny" :disabled="saving || voiceBusy" @click="onCloneRow(rowKey)">克隆</NButton>
                <NButton
                  text
                  type="error"
                  size="tiny"
                  :disabled="
                    status === 2 ||
                    voiceBusy ||
                    (record.record.id != null && String(record.record.id) !== '')
                  "
                  @click="onRemoveRow(rowKey, status, record.record.id)"
                >
                  删
                </NButton>
              </div>
            </template>
          </SheetTable>
        </div>
        <NEmpty v-else-if="!loading" description="请点击查询加载数据，或新增行录入" />
      </NSpin>
    </div>

    <RecordPreviewModal
      ref="previewModalRef"
      :form-config="formConfig"
      :table-rows="tableRows"
      :record-ce-base="recordCeBase"
      :selected-sheet-code="selectedSheetCode"
      :patient-id="editorPatientId"
      :visit-id="editorVisitId"
      :operator="operator"
      :external-params="editorExternalParams"
      :preview-host="previewHost"
    />

    <VoiceInputModal
      v-model:show="voiceShow"
      :fields="voiceFields"
      :current-values="voiceCurrentValues"
      :row-label="voiceRowLabel"
      :applying="voiceApplying"
      @confirm="onVoiceConfirm"
      @cancel="onVoiceCancel"
    />
  </div>
</template>

<style scoped src="./BedSheetRecordView.css"></style>
