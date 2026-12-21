<script setup lang="ts">
/**
 * 床旁流程步骤：一条作业类别 = 一条流程。
 * 每个步骤单独控制「回写 HIS」；开启才推 HIS，关闭只记本地。
 * 动作按排序线性推进，作业上只存 currentAction 单指针；配置为活配置，改动立即影响在途作业。
 */
import { computed, h, onMounted, reactive, ref } from 'vue'
import {
  NButton,
  NCard,
  NDataTable,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NScrollbar,
  NSelect,
  NSpace,
  NSwitch,
  NTag,
  NText,
  useDialog,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns, SelectOption } from 'naive-ui'
import {
  BEDSIDE_FLOW_OPTIONS,
  SCAN_EXPECT_OPTIONS,
  STEP_TYPE_OPTIONS,
  deleteBedsideFlowStep,
  listBedsideFlowSteps,
  upsertBedsideFlowStep,
  type BedsideFlowStep,
  type BedsideScanStep,
} from '../api/bedsideFlowSteps'

const message = useMessage()
const dialog = useDialog()

const loading = ref(false)
const saving = ref(false)
const show = ref(false)
const rows = ref<BedsideFlowStep[]>([])

/** 筛选：流程（全院唯一一套配置）；一条类别 = 一条流程。 */
const filterCategory = ref<string>('MED_ORAL')

const form = reactive({
  id: '',
  category: 'MED_ORAL',
  flowVersion: 1,
  action: '',
  actionName: '',
  stepType: 'EXEC',
  isEntry: false,
  sortNo: 10,
  required: false,
  enabled: true,
  hisWriteback: false,
  scanKeys: [] as string[],
  requireSecondCheck: false,
  promptRates: false,
  sheetCode: '',
  resultStep: false,
  extractJsonata: '',
  intervalMinutes: 15 as number | null,
  enforceInterval: true,
  remark: '',
  uiExtra: {} as Record<string, unknown>,
})

const categoryOptions: SelectOption[] = BEDSIDE_FLOW_OPTIONS.map((o) => ({ ...o }))
const typeOptions: SelectOption[] = STEP_TYPE_OPTIONS.map((o) => ({ ...o }))
const expectOptions: SelectOption[] = SCAN_EXPECT_OPTIONS.map((o) => ({ ...o }))
const SCAN_PRESET: Record<string, BedsideScanStep> = {
  'pat.bedNo': { op: 'scan', label: '床号', expect: 'pat.bedNo', scope: 'patient' },
  'pat.cureNo': { op: 'scan', label: '腕带', expect: 'pat.cureNo', scope: 'patient' },
  'pat.medicalRecordNo': { op: 'scan', label: '病案号', expect: 'pat.medicalRecordNo', scope: 'patient' },
  'plan.barcode': { op: 'scan', label: '药品/试管', expect: 'plan.barcode', scope: 'task' },
}

const labelOf = (category: string): string => {
  const hit = categoryOptions.find((o) => o.value === category)
  return typeof hit?.label === 'string' ? hit.label : category
}
const flowLabel = computed(() => labelOf(filterCategory.value))

const isTourStep = computed(() => form.stepType === 'TOUR')
const isRecordStep = computed(() => form.stepType === 'RECORD')
const isEntryStep = computed(() => form.isEntry)
const canPromptRates = computed(
  () => form.category === 'INFUSION' && form.action.trim().toUpperCase() === 'START',
)

function toScanKey(expect: string | undefined): string | null {
  const k = (expect ?? '').trim()
  return k in SCAN_PRESET ? k : null
}

async function load() {
  loading.value = true
  try {
    rows.value = await listBedsideFlowSteps({
      category: filterCategory.value,
    })
  } catch (e) {
    rows.value = []
    message.error(e instanceof Error ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

/** 当前流程版本（步骤行自带版本，用于标题与新增默认值）。 */
const currentVersion = computed(() => rows.value[0]?.flowVersion ?? 1)
const stepSaving = ref('')

/** 节点开关：单步是否回写 HIS；关闭则只记本地。 */
async function toggleStepWriteback(row: BedsideFlowStep, enabled: boolean) {
  stepSaving.value = row.id
  try {
    const vo = await upsertBedsideFlowStep({
      id: row.id,
      category: row.category,
      flowVersion: row.flowVersion,
      action: row.action,
      actionName: row.actionName,
      stepType: row.stepType,
      isEntry: row.isEntry,
      sortNo: row.sortNo,
      required: row.required,
      enabled: row.enabled,
      scan: row.scan,
      uiOptions: row.uiOptions,
      hisWriteback: enabled,
      name: row.name,
      remark: row.remark,
    })
    row.hisWriteback = vo.hisWriteback
    message.success(vo.hisWriteback ? '该节点执行前需 HIS ACK' : '该节点只记本地')
  } catch (e) {
    message.error(e instanceof Error ? e.message : '保存节点开关失败')
  } finally {
    stepSaving.value = ''
  }
}

async function changeCategory() {
  await load()
}

onMounted(async () => {
  await load()
})

function openCreate() {
  form.id = ''
  form.category = filterCategory.value
  form.flowVersion = currentVersion.value
  form.action = ''
  form.actionName = ''
  form.stepType = 'EXEC'
  form.isEntry = false
  form.sortNo = (rows.value.reduce((max, r) => Math.max(max, r.sortNo), 0) || 0) + 10
  form.required = false
  form.enabled = true
  form.hisWriteback = false
  form.scanKeys = ['pat.bedNo', 'pat.cureNo', 'plan.barcode']
  form.requireSecondCheck = false
  form.promptRates = false
  form.sheetCode = ''
  form.resultStep = false
  form.extractJsonata = ''
  form.intervalMinutes = 15
  form.enforceInterval = true
  form.remark = ''
  form.uiExtra = {}
  show.value = true
}

function openEdit(row: BedsideFlowStep) {
  form.id = row.id
  form.category = row.category
  form.flowVersion = row.flowVersion
  form.action = row.action
  form.actionName = row.actionName
  form.stepType = row.stepType
  form.isEntry = row.isEntry === true
  form.sortNo = row.sortNo
  form.required = row.required
  form.enabled = row.enabled
  form.hisWriteback = row.hisWriteback === true
  form.scanKeys = (row.scan ?? [])
    .map((s) => toScanKey(s.expect))
    .filter((k): k is string => k != null)
  const ui: Record<string, unknown> = { ...(row.uiOptions ?? {}) }
  form.requireSecondCheck = ui.requireSecondCheck === true
  form.promptRates = ui.promptRates === true
  form.sheetCode = typeof ui.sheetCode === 'string' ? ui.sheetCode : ''
  form.resultStep = ui.resultStep === true
  form.extractJsonata = typeof ui.extractJsonata === 'string' ? ui.extractJsonata : ''
  const minutes = Number(ui.intervalMinutes)
  form.intervalMinutes = Number.isFinite(minutes) && minutes > 0 ? minutes : 15
  form.enforceInterval = ui.enforceInterval !== false
  form.remark = row.remark ?? ''
  delete ui.requireSecondCheck
  delete ui.promptRates
  delete ui.sheetCode
  delete ui.resultStep
  delete ui.extractJsonata
  delete ui.intervalMinutes
  delete ui.enforceInterval
  // 未知键原样保留，保存时合并回去
  form.uiExtra = ui
  show.value = true
}

async function submit() {
  const action = form.action.trim().toUpperCase()
  const actionName = form.actionName.trim()
  if (!action || !actionName) {
    message.warning('动作编码与名称不能为空')
    return
  }
  if (isRecordStep.value && !form.sheetCode.trim()) {
    message.warning('文书类型必须填写文书编码')
    return
  }
  if (form.resultStep && (form.category !== 'SKIN' || !isRecordStep.value)) {
    message.warning('皮试结果步仅适用于 SKIN 流程的文书步骤')
    return
  }
  if (form.resultStep && form.hisWriteback && !form.extractJsonata.trim()) {
    message.warning('皮试结果步开启 HIS 回写时必须配置抽数 JSONata')
    return
  }
  const scan = form.scanKeys
    .map((k) => SCAN_PRESET[k])
    .filter((s): s is BedsideScanStep => s != null)
  const uiOptions: Record<string, unknown> = { ...form.uiExtra }
  if (!isEntryStep.value) uiOptions.requireSecondCheck = form.requireSecondCheck
  if (canPromptRates.value) uiOptions.promptRates = form.promptRates
  if (isTourStep.value) {
    uiOptions.intervalMinutes = form.intervalMinutes ?? 15
    uiOptions.enforceInterval = form.enforceInterval
  }
  if (isRecordStep.value) {
    const sheet = form.sheetCode.trim()
    if (sheet) uiOptions.sheetCode = sheet
    if (form.resultStep) uiOptions.resultStep = true
    const extract = form.extractJsonata.trim()
    if (extract) uiOptions.extractJsonata = extract
  }
  saving.value = true
  try {
    await upsertBedsideFlowStep({
      id: form.id || undefined,
      category: form.category,
      flowVersion: form.flowVersion,
      action,
      actionName,
      stepType: form.stepType,
      isEntry: form.isEntry,
      sortNo: form.sortNo,
      required: form.required,
      enabled: form.enabled,
      scan,
      uiOptions,
      hisWriteback: form.hisWriteback,
      name: actionName,
      remark: form.remark.trim(),
    })
    message.success('已保存')
    show.value = false
    filterCategory.value = form.category
    await load()
  } catch (e) {
    message.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

function confirmDelete(row: BedsideFlowStep) {
  dialog.warning({
    title: '删除步骤',
    content: `确认删除 ${row.category}.${row.action}（${row.actionName}）？在途作业会自动跳过该步。`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await deleteBedsideFlowStep(row.id)
        message.success('已删除')
        await load()
      } catch (e) {
        message.error(e instanceof Error ? e.message : '删除失败')
      }
    },
  })
}

const typeLabel: Record<string, string> = {
  EXEC: '执行',
  TOUR: '巡视',
  RECORD: '文书',
}

const columns = computed<DataTableColumns<BedsideFlowStep>>(() => [
  { title: '排序', key: 'sortNo', width: 72 },
  {
    title: '步骤',
    key: 'action',
    width: 130,
    render: (r) =>
      h(NSpace, { size: 4, align: 'center' }, () => [
        h('span', r.action),
        r.required ? h(NTag, { size: 'small', type: 'warning', bordered: false }, () => '核心') : null,
      ]),
  },
  { title: '名称', key: 'actionName', width: 140, ellipsis: { tooltip: true } },
  {
    title: '类型',
    key: 'stepType',
    width: 140,
    render: (r) => {
      const base = typeLabel[r.stepType] ?? r.stepType
      return h(
        NTag,
        {
          size: 'small',
          bordered: false,
          type: r.isEntry ? 'error' : r.stepType === 'RECORD' ? 'warning' : r.stepType === 'TOUR' ? 'info' : 'success',
        },
        () => (r.isEntry ? `${base} · 独立入口` : base),
      )
    },
  },
  {
    title: '启用',
    key: 'enabled',
    width: 74,
    render: (r) =>
      h(
        NTag,
        { size: 'small', type: r.enabled ? 'success' : 'default', bordered: false },
        () => (r.enabled ? '启用' : '停用'),
      ),
  },
  {
    title: '扫码',
    key: 'scan',
    width: 76,
    render: (r) => String(r.scan?.length ?? 0),
  },
  {
    title: '节点回写 HIS',
    key: 'hisWriteback',
    width: 170,
    render: (r) =>
      h(NSpace, { size: 6, align: 'center' }, () => [
        h(NSwitch, {
          value: r.hisWriteback,
          size: 'small',
          loading: stepSaving.value === r.id,
          'onUpdate:value': (v: boolean) => void toggleStepWriteback(r, v),
        }),
        h(NText, { depth: 3, size: 'small' }, () => (r.hisWriteback ? '需 ACK' : '本地')),
      ]),
  },
  {
    title: '选项',
    key: 'options',
    minWidth: 200,
    ellipsis: { tooltip: true },
    render: (r) => {
      const ui = r.uiOptions ?? {}
      const parts: string[] = []
      if (ui.requireSecondCheck === true) parts.push('双人核对')
      if (r.stepType === 'TOUR') {
        const m = Number(ui.intervalMinutes)
        parts.push(`${Number.isFinite(m) && m > 0 ? m : 15}分·${ui.enforceInterval === false ? '可提前' : '强制'}`)
      }
      if (typeof ui.sheetCode === 'string' && ui.sheetCode) parts.push(`文书 ${ui.sheetCode}`)
      if (ui.resultStep === true) parts.push('皮试结果步')
      if (ui.promptRates === true) parts.push('滴速弹窗')
      return parts.join(' / ') || '—'
    },
  },
  {
    title: '操作',
    key: 'act',
    width: 120,
    fixed: 'right',
    render: (r) =>
      h(NSpace, { size: 4 }, () => [
        h(NButton, { size: 'small', text: true, type: 'primary', onClick: () => openEdit(r) }, () => '编辑'),
        h(NButton, { size: 'small', text: true, type: 'error', onClick: () => confirmDelete(r) }, () => '删除'),
      ]),
  },
])
</script>

<template>
  <NCard :bordered="false" class="page page-fill" title="床旁流程">
    <div class="flow-config">
      <NSelect
        v-model:value="filterCategory"
        :options="categoryOptions"
        style="width: 160px"
        @update:value="changeCategory"
      />
      <div class="section-title">流程配置 · {{ flowLabel }}（v{{ currentVersion }}）</div>
    </div>
    <p class="hint">
      一条类别即一条流程；每个步骤单独控制「回写 HIS」：开启则执行前必须取得 HIS 明确 ACK，关闭则只记本地。文书步骤在出站前按本步骤抽数。
    </p>
    <div class="section-head">
      <div class="section-title">步骤配置 · {{ flowLabel }}（v{{ currentVersion }}）</div>
      <NSpace>
        <NButton size="small" :loading="loading" @click="load">刷新</NButton>
        <NButton size="small" type="primary" @click="openCreate">新增步骤</NButton>
      </NSpace>
    </div>

    <div class="table-host">
      <NDataTable
        :columns="columns"
        :data="rows"
        :loading="loading"
        size="small"
        :row-key="(row: BedsideFlowStep) => row.id"
        :pagination="{ pageSize: 20 }"
        :scroll-x="1160"
        flex-height
      />
    </div>

    <NModal
      v-model:show="show"
      preset="card"
      :title="form.id ? `编辑步骤 · ${form.category}.${form.action}` : `新增步骤 · ${form.category}`"
      style="width: 760px; max-width: 94vw"
    >
      <NScrollbar style="height: min(68vh, 620px)">
        <NForm label-placement="top">
          <div class="grid">
            <NFormItem label="流程">
              <NInput v-model:value="form.category" disabled />
            </NFormItem>
            <NFormItem label="版本">
              <NInputNumber v-model:value="form.flowVersion" :min="1" />
            </NFormItem>
            <NFormItem label="动作编码">
              <NInput v-model:value="form.action" placeholder="EXEC / START / END / RESULT" />
            </NFormItem>
            <NFormItem label="步骤名称">
              <NInput v-model:value="form.actionName" maxlength="64" />
            </NFormItem>
            <NFormItem label="类型">
              <NSelect v-model:value="form.stepType" :options="typeOptions" />
            </NFormItem>
            <NFormItem label="排序">
              <NInputNumber v-model:value="form.sortNo" :min="0" :max="9999" style="width: 100%" />
            </NFormItem>
            <NFormItem label="启用">
              <NSwitch v-model:value="form.enabled" />
            </NFormItem>
            <NFormItem label="节点回写 HIS（需 ACK）">
              <NSwitch v-model:value="form.hisWriteback" />
            </NFormItem>
            <NFormItem label="独立入口">
              <NSwitch v-model:value="form.isEntry" />
            </NFormItem>
            <NFormItem label="双人核对">
              <NSwitch v-model:value="form.requireSecondCheck" :disabled="isEntryStep" />
            </NFormItem>
            <NFormItem v-if="canPromptRates" label="滴速弹窗">
              <NSwitch v-model:value="form.promptRates" />
            </NFormItem>
            <template v-if="isTourStep">
              <NFormItem label="巡视时长（分钟）">
                <NInputNumber v-model:value="form.intervalMinutes" :min="1" :max="1440" style="width: 100%" />
              </NFormItem>
              <NFormItem label="强制满时长">
                <NSwitch v-model:value="form.enforceInterval" />
              </NFormItem>
            </template>
            <template v-if="isRecordStep">
              <NFormItem label="文书编码">
                <NInput v-model:value="form.sheetCode" placeholder="如 SKIN_TEST" />
              </NFormItem>
              <NFormItem v-if="form.category === 'SKIN'" label="皮试结果步（归档后发送结果）">
                <NSwitch v-model:value="form.resultStep" />
              </NFormItem>
              <NFormItem label="抽数 JSONata（出站前求值）" class="full">
                <NInput
                  v-model:value="form.extractJsonata"
                  type="textarea"
                  :autosize="{ minRows: 3, maxRows: 10 }"
                  placeholder="对本次归档明细求值；普通步骤发送 details，皮试结果解析固定结果契约"
                />
              </NFormItem>
            </template>
            <NFormItem label="说明" class="full">
              <NInput v-model:value="form.remark" type="textarea" :rows="2" maxlength="255" />
            </NFormItem>
          </div>

          <NFormItem label="扫码步骤">
            <div class="steps">
              <div v-for="(_k, i) in form.scanKeys" :key="i" class="step">
                <NInput v-model:value="form.scanKeys[i]" placeholder="比对路径" />
                <NButton size="small" text type="error" @click="form.scanKeys.splice(i, 1)">删除</NButton>
              </div>
              <NSelect
                :value="null"
                :options="expectOptions"
                placeholder="加一项扫码凭证"
                style="width: 240px"
                @update:value="(v: string) => form.scanKeys.push(v)"
              />
            </div>
          </NFormItem>
        </NForm>
      </NScrollbar>
      <template #footer>
        <NSpace justify="end">
          <NButton @click="show = false">取消</NButton>
          <NButton type="primary" :loading="saving" @click="submit">保存</NButton>
        </NSpace>
      </template>
    </NModal>
  </NCard>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.flow-config {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  padding: 10px 14px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
}

.section-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.section-title {
  font-weight: 600;
}

.hint {
  margin: 0;
  color: var(--color-text-muted);
  font-size: 13px;
}

.grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 16px;
}

.grid :deep(.full) {
  grid-column: 1 / -1;
}

.steps {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}

.step {
  display: flex;
  gap: 8px;
  align-items: center;
}
</style>
