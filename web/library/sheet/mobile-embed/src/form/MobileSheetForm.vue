<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, provide, reactive, ref, shallowRef, watch } from 'vue'
import { Loading, showToast } from 'vant'

import { SheetEngine, TableSheetHostRuntime } from '@sheet/core'
import type {
  RecordData,
  SheetConfigData,
  SheetInteractionMode,
} from '@sheet/core'

import FieldStack from './FieldStack.vue'
import { MOBILE_SHEET_HOST_KEY, type MobileSheetFormHost } from './mobileSheetHost'
import { fieldViewOf as fieldViewFromEngine } from './tableSheet/rowFieldVm'
import { useSheetEngineProviderKey } from './useSheetEngine'
import type { FieldViewModel, GlobalMessage } from './useSheetEngine'
import { prepareSheetVoiceInput } from './voice/sheetVoiceFields'

defineOptions({ inheritAttrs: false })

const props = defineProps<{
  config: SheetConfigData
  record?: RecordData | null
  operator?: { code?: string | null; name?: string | null }
  patientId?: string | null
  visitId?: string | null
  externalParams?: Record<string, unknown>
  host?: MobileSheetFormHost
  interactionMode?: SheetInteractionMode
}>()

const emit = defineEmits<{
  recordChange: [data: RecordData]
  scoreChange: [score: number | null]
  ready: [
    api: {
      registerParams: (params: Record<string, unknown>) => Promise<void>
      clearExternalParams: () => Promise<void>
    },
  ]
}>()

provide(
  MOBILE_SHEET_HOST_KEY,
  computed(() => props.host),
)

const engine = new SheetEngine({
  confirm: props.host?.confirm,
  api: props.host?.api,
  serverSql: props.host?.serverSql,
  crossSheetData: props.host?.crossSheetData,
  tableSheet: props.host?.tableSheet,
  operator: props.operator,
  interactionMode: props.interactionMode ?? 'edit',
})

const state = reactive({
  loading: false,
  ready: false,
  fieldOrder: [] as string[],
  fields: {} as Record<string, FieldViewModel>,
  messages: [] as GlobalMessage[],
})

const tableRev = ref(0)
const tableRuntime = shallowRef<TableSheetHostRuntime | null>(null)
let unsubscribe: (() => void) | null = null
let loadGen = 0
/** recordChange 异步导出序号：只 emit 最新一次 */
let recordChangeGen = 0

function destroyTableRuntime(): void {
  tableRuntime.value?.destroy()
  tableRuntime.value = null
  tableRev.value = 0
}

async function mountTableRuntime(): Promise<void> {
  destroyTableRuntime()
  const ds = props.host?.tableSheet
  if (!ds) return
  const canAdd = (props.interactionMode ?? 'edit') === 'edit'
  const rt = new TableSheetHostRuntime(
    () => engine,
    ds,
    {
      patientId: props.patientId,
      visitId: props.visitId,
      externalParams: { ...(props.externalParams ?? {}) },
      operator: props.operator,
      interactionMode: props.interactionMode ?? 'edit',
      includeAddRow: canAdd,
    },
    () => {
      tableRev.value += 1
    },
  )
  tableRuntime.value = rt
  await rt.mount(props.config)
  tableRev.value += 1
}

function refreshAll(): void {
  const order = engine.getItems().map((i) => i.code)
  const fields: Record<string, FieldViewModel> = {}
  for (const code of order) {
    const vm = fieldViewFromEngine(engine, code)
    if (vm) fields[code] = vm
  }
  state.fieldOrder = order
  state.fields = fields
}

function subscribe(): void {
  unsubscribe = engine.subscribe({
    onFieldChange: (code, value, text, additionalText) => {
      const vm = state.fields[code]
      if (!vm) return
      vm.data.value = value
      vm.data.text = text
      vm.data.additionalText = additionalText
      vm.errors = engine.getFieldErrors(code)
    },
    onVisibilityChange: (code, visible) => {
      const vm = state.fields[code]
      if (vm) vm.ui.visible = visible
    },
    onRequiredChange: (code, required) => {
      const vm = state.fields[code]
      if (vm) vm.ui.required = required
    },
    onReadonlyChange: (code) => {
      const vm = state.fields[code]
      if (!vm) return
      const snap = engine.getFieldState(code)
      vm.ui.isReadonly = snap.ui.isReadonly
      vm.ui.disabled = snap.ui.disabled
    },
    onStyleChange: (code, style) => {
      const vm = state.fields[code]
      if (vm) vm.ui.style = style
    },
    onOptionsChange: (code, options) => {
      const vm = state.fields[code]
      if (vm) vm.options = options
    },
    onValidationChange: (code, _isValid, errors) => {
      const vm = state.fields[code]
      if (vm) vm.errors = errors
    },
    onMessage: (type, message) => {
      state.messages.push({ type, message, ts: Date.now() })
      showToast({ type: type === 'error' ? 'fail' : 'success', message })
    },
    onLoading: (loading) => {
      state.loading = loading
    },
    onScoreChange: (score) => {
      emit('scoreChange', score)
    },
    onRecordChange: () => {
      refreshAll()
      const seq = ++recordChangeGen
      void composeExport().then((data) => {
        if (seq !== recordChangeGen) return
        emit('recordChange', data)
      })
    },
  })
}

watch(
  () => props.record,
  (rec, prev) => {
    if (!state.ready || rec === prev) return
    const gen = ++loadGen
    void (async () => {
      state.loading = true
      try {
        if (props.externalParams) await engine.setExternalParams(props.externalParams)
        if (gen !== loadGen) return
        if (rec) await engine.importJSON(rec)
        else await engine.createData(props.config.code, props.patientId, props.visitId)
        if (gen !== loadGen) return
        await mountTableRuntime()
        if (gen !== loadGen) return
        refreshAll()
      } finally {
        if (gen === loadGen) state.loading = false
      }
    })()
  },
)

async function registerParams(params: Record<string, unknown>): Promise<void> {
  if (!state.ready) return
  await engine.setExternalParams(params)
  await tableRuntime.value?.setExternalParams(params)
}

async function composeExport(options?: { changedOnly?: boolean }): Promise<RecordData> {
  await tableRuntime.value?.awaitProjections()
  const parent = engine.exportJSON(options)
  return tableRuntime.value ? tableRuntime.value.composeExport(parent, options) : parent
}

async function validateAllMerged(): Promise<{
  valid: boolean
  errors: Record<string, string[]>
}> {
  await tableRuntime.value?.awaitProjections()
  // 父引擎不验 TableSheet 表内列必填；有 runtime 时合并 validateChildren
  const parent = await engine.validateAll()
  if (!tableRuntime.value) return parent
  const child = await tableRuntime.value.validateChildren()
  return {
    valid: parent.valid && child.valid,
    errors: { ...parent.errors, ...child.errors },
  }
}

async function clearExternalParams(): Promise<void> {
  await engine.clearExternalParams()
}

async function init(): Promise<void> {
  const gen = ++loadGen
  state.loading = true
  state.ready = false
  try {
    unsubscribe?.()
    unsubscribe = null
    destroyTableRuntime()
    if (props.operator) engine.setOperator(props.operator.code, props.operator.name)
    if (gen !== loadGen) return
    subscribe()
    engine.loadConfig(props.config)
    if (props.externalParams) await engine.setExternalParams(props.externalParams)
    if (gen !== loadGen) return
    if (props.record) await engine.importJSON(props.record)
    else await engine.createData(props.config.code, props.patientId, props.visitId)
    if (gen !== loadGen) return
    await mountTableRuntime()
    if (gen !== loadGen) return
    refreshAll()
    state.ready = true
    {
      const seq = ++recordChangeGen
      void composeExport().then((data) => {
        if (seq !== recordChangeGen) return
        emit('recordChange', data)
      })
    }
    emit('ready', { registerParams, clearExternalParams })
  } catch (e) {
    if (gen !== loadGen) return
    const msg = e instanceof Error ? e.message : String(e)
    state.messages.push({ type: 'error', message: `表单初始化失败：${msg}`, ts: Date.now() })
    showToast({ type: 'fail', message: msg })
  } finally {
    if (gen === loadGen) state.loading = false
  }
}

onMounted(() => {
  void init()
})

onBeforeUnmount(() => {
  unsubscribe?.()
  destroyTableRuntime()
})

watch(
  () => props.config,
  () => {
    void init()
  },
)

watch(
  () => props.operator,
  (op) => {
    engine.setOperator(op?.code, op?.name)
  },
)

watch(
  () => props.externalParams,
  (params) => {
    if (!state.ready || !params) return
    void registerParams(params)
  },
  { deep: true },
)

watch(
  () => props.host,
  (host) => {
    engine.setHost(host ?? {})
  },
  { deep: true },
)

watch(
  () => props.interactionMode,
  (mode) => {
    engine.setInteractionMode(mode ?? 'edit')
    // 10-H2：归档/只读软切换同步表格加删行锁（构造期 ctx 不跟随切换）
    tableRuntime.value?.setInteractionMode(mode ?? 'edit')
    if (state.ready) refreshAll()
  },
)

function getVoiceInput() {
  if (!state.ready) return { fields: [], currentValues: {} }
  return prepareSheetVoiceInput(props.config, engine)
}

async function applyVoiceValues(rows: Array<{ code: string; value: string }>) {
  for (const row of rows) {
    if (!row?.code) continue
    await engine.setFieldValue(row.code, row.value)
  }
}

defineExpose({
  engine,
  state,
  registerParams,
  clearExternalParams,
  exportJSON: (o?: { changedOnly?: boolean }) => composeExport(o),
  validateAll: () => validateAllMerged(),
  getVoiceInput,
  applyVoiceValues,
})

function dismissMessage(ts: number): void {
  const idx = state.messages.findIndex((m) => m.ts === ts)
  if (idx >= 0) state.messages.splice(idx, 1)
}

provide(useSheetEngineProviderKey(), {
  state,
  engine,
  setValue: (
    code: string,
    value: string | null,
    text?: string | null,
    additionalText?: string | null,
  ) => engine.setFieldValue(code, value, text, additionalText),
  dismissMessage,
})

const loading = computed(() => state.loading)
</script>

<template>
  <div class="mobile-sheet-form" v-bind="$attrs">
    <div v-if="loading" class="loading-mask">
      <Loading vertical>加载中…</Loading>
    </div>
    <template v-if="state.ready">
      <FieldStack
        :table-runtime="tableRuntime"
        :table-revision="tableRev"
        :readonly="interactionMode === 'readonly'"
      />
    </template>
    <div v-else-if="!loading" class="idle">文书未就绪</div>
  </div>
</template>

<style scoped>
.mobile-sheet-form {
  position: relative;
  min-height: 120px;
  background: #f5f7fa;
}
.loading-mask {
  display: flex;
  justify-content: center;
  padding: 48px 16px;
}
.idle {
  padding: 24px 16px;
  color: #8494a1;
  font-size: 13px;
  text-align: center;
}
</style>
