<script setup lang="ts">
import { computed, onBeforeUnmount, provide, reactive, ref, toRef, watch } from 'vue'
import { NMessageProvider, NSpin } from 'naive-ui'
import type { MessageProviderProps } from 'naive-ui'

import {
  SheetEngine,
  isFlagOn,
  isPresentationOmittedControlType,
  toFlag,
} from '@sheet/core'
import type {
  RecordData,
  SheetConfigData,
  SheetInteractionMode,
} from '@sheet/core'

import { createAsyncMutex } from '../composables/useAsyncMutex'
import type { FieldViewModel, GlobalMessage } from '../composables/fieldTypes'
import { SHEET_FORM_HOST_KEY, type SheetFormHost } from '../composables/sheetFormHost'
import { sheetThemeStyle } from '../theme'
import type { SheetTableTheme } from '../theme'
import FormField from './form/FormField.vue'
import TableMessageBridge from './table/TableMessageBridge.vue'

defineOptions({ inheritAttrs: false })

/**
 * SheetForm：轻量单表（栅格表单，非 CE）。
 * 适用临时整改单等；Image/Video/File 需 host.uploadFile。
 * 不进展示：DataSource / Hidden / TableSheet。
 */

export type { SheetFormHost }

const props = defineProps<{
  config: SheetConfigData
  /** 初始记录；null=新建 */
  record?: RecordData | null
  operator?: { code?: string | null; name?: string | null }
  patientId?: string | null
  visitId?: string | null
  externalParams?: Record<string, unknown>
  host?: SheetFormHost
  theme?: SheetTableTheme | null
  interactionMode?: SheetInteractionMode
}>()

const emit = defineEmits<{
  ready: [
    api: {
      registerParams: (params: Record<string, unknown>) => Promise<void>
      clearExternalParams: () => Promise<void>
    },
  ]
  change: [record: RecordData]
}>()

provide(SHEET_FORM_HOST_KEY, toRef(props, 'host'))

const themeStyle = computed(() => sheetThemeStyle(props.theme))
const mutex = createAsyncMutex()

const loading = ref(false)
const ready = ref(false)
const fields = reactive<Record<string, FieldViewModel>>({})
const fieldOrder = ref<string[]>([])
const messages = reactive<GlobalMessage[]>([])
const recordStatus = ref<0 | 1 | 2>(0)

let engine: SheetEngine | null = null
let unsubscribe: (() => void) | null = null
let loadGen = 0
let suppressChange = false

const formLocked = computed(() => (props.interactionMode ?? 'edit') !== 'edit' || recordStatus.value === 2)

const visibleCodes = computed(() =>
  fieldOrder.value.filter((code) => {
    const vm = fields[code]
    if (!vm) return false
    if (isPresentationOmittedControlType(vm.item.controlType)) return false
    if (isFlagOn(toFlag(vm.item.ext?.Hide))) return false
    return isFlagOn(vm.ui.visible)
  }),
)

function fieldViewOf(eng: SheetEngine, code: string): FieldViewModel {
  const item = eng.getItem(code)!
  const snap = eng.getFieldState(code)
  return {
    code,
    item,
    data: {
      value: snap.data.value,
      text: snap.data.text,
      additionalText: snap.data.additionalText,
    },
    ui: {
      visible: snap.ui.visible,
      required: snap.ui.required,
      isReadonly: snap.ui.isReadonly,
      disabled: snap.ui.disabled,
      style: snap.ui.style,
    },
    options: snap.options,
    errors: snap.errors,
  }
}

function refreshFields(): void {
  if (!engine) return
  const order = engine.getItems().map((i) => i.code)
  const next: Record<string, FieldViewModel> = {}
  for (const code of order) {
    next[code] = fieldViewOf(engine, code)
  }
  for (const code of Object.keys(fields)) {
    if (!(code in next)) delete fields[code]
  }
  Object.assign(fields, next)
  fieldOrder.value = order
  const rec = engine.exportJSON().record
  recordStatus.value = (rec.status ?? 0) as 0 | 1 | 2
}

function emitChange(): void {
  if (!ready.value || !engine || suppressChange) return
  emit('change', engine.exportJSON())
}

function subscribe(eng: SheetEngine): void {
  unsubscribe?.()
  unsubscribe = eng.subscribe({
    onFieldChange: (code, value, text, additionalText) => {
      const vm = fields[code]
      if (!vm) return
      vm.data.value = value
      vm.data.text = text
      vm.data.additionalText = additionalText
      vm.errors = eng.getFieldErrors(code)
      emitChange()
    },
    onVisibilityChange: (code, visible) => {
      const vm = fields[code]
      if (vm) vm.ui.visible = visible
    },
    onRequiredChange: (code, required) => {
      const vm = fields[code]
      if (vm) vm.ui.required = required
    },
    onReadonlyChange: (code) => {
      const vm = fields[code]
      if (!vm) return
      const snap = eng.getFieldState(code)
      vm.ui.isReadonly = snap.ui.isReadonly
      vm.ui.disabled = snap.ui.disabled
    },
    onStyleChange: (code, style) => {
      const vm = fields[code]
      if (vm) vm.ui.style = style
    },
    onOptionsChange: (code, options) => {
      const vm = fields[code]
      if (vm) vm.options = options
    },
    onValidationChange: (code, _ok, errors) => {
      const vm = fields[code]
      if (vm) vm.errors = errors
    },
    onMessage: (type, message) => {
      messages.push({ type, message, ts: Date.now() })
    },
    onRecordChange: () => {
      refreshFields()
      emitChange()
    },
  })
}

function dispose(): void {
  unsubscribe?.()
  unsubscribe = null
  engine = null
}

async function boot(): Promise<void> {
  const gen = ++loadGen
  loading.value = true
  ready.value = false
  dispose()
  const eng = new SheetEngine({
    confirm: props.host?.confirm,
    api: props.host?.api,
    serverSql: props.host?.serverSql,
    crossSheetData: props.host?.crossSheetData,
    operator: props.operator,
    interactionMode: props.interactionMode ?? 'edit',
  })
  try {
    if (props.operator) {
      eng.setOperator(props.operator.code, props.operator.name)
    }
    eng.setInteractionMode(props.interactionMode ?? 'edit')
    eng.loadConfig(props.config)
    if (props.externalParams) {
      await eng.setExternalParams(props.externalParams)
    }
    if (props.record) {
      await eng.importJSON(props.record)
    } else {
      await eng.createData(props.config.code, props.patientId, props.visitId)
    }
    if (gen !== loadGen) {
      return
    }
    engine = eng
    subscribe(eng)
    refreshFields()
    ready.value = true
    emit('ready', {
      registerParams: async (params) => {
        await mutex.run(async () => {
          if (!engine) return
          await engine.setExternalParams(params)
          refreshFields()
        })
      },
      clearExternalParams: async () => {
        await mutex.run(async () => {
          if (!engine) return
          await engine.setExternalParams({})
          refreshFields()
        })
      },
    })
  } finally {
    if (gen === loadGen) loading.value = false
  }
}

async function onFieldUpdate(
  code: string,
  value: string | null,
  text?: string | null,
  additionalText?: string | null,
): Promise<void> {
  if (!engine || formLocked.value) return
  await mutex.run(async () => {
    if (!engine) return
    await engine.setFieldValue(code, value, text, additionalText)
    refreshFields()
    emitChange()
  })
}

function exportJSON(): RecordData {
  if (!engine) throw new Error('[SheetForm] not ready')
  return engine.exportJSON()
}

async function validateAll(): Promise<{ valid: boolean; errors: Record<string, string[]> }> {
  if (!engine) return { valid: false, errors: { _: ['表单未就绪'] } }
  const result = await engine.validateAll()
  refreshFields()
  return result
}

function getEngine(): SheetEngine | null {
  return engine
}

// 10-H5：仅 config 变化才整表重建（首次 immediate 引导）。
watch(
  () => props.config,
  () => {
    void boot()
  },
  { deep: false, immediate: true },
)

// 10-H5：interactionMode 软切换——不重建引擎，保留已填数据（与 CeSheetForm 契约一致）。
watch(
  () => props.interactionMode,
  (mode) => {
    if (!engine || !ready.value) return
    engine.setInteractionMode(mode ?? 'edit')
    refreshFields()
  },
)

// 10-H5：record 变化用 importJSON 回填，不整表重建；record=null 不清空用户已填内容。
watch(
  () => props.record,
  (rec) => {
    if (!engine || !ready.value || !rec) return
    void mutex.run(async () => {
      if (!engine) return
      await engine.importJSON(rec)
      refreshFields()
    })
  },
)

onBeforeUnmount(() => {
  dispose()
})

defineExpose({
  exportJSON,
  validateAll,
  getEngine,
  ready,
})

const msgPlacement = 'top' as MessageProviderProps['placement']
</script>

<template>
  <div class="sheet-form" :style="themeStyle">
    <NMessageProvider :placement="msgPlacement">
      <TableMessageBridge :messages="messages" />
      <NSpin :show="loading">
        <div v-if="ready" class="sheet-form-body">
          <FormField
            v-for="code in visibleCodes"
            :key="code"
            :vm="fields[code]!"
            :form-locked="formLocked"
            @update="(v, t, a) => onFieldUpdate(code, v, t, a)"
          />
          <div v-if="!visibleCodes.length" class="sheet-form-empty">无可填项</div>
        </div>
      </NSpin>
    </NMessageProvider>
  </div>
</template>

<style scoped>
.sheet-form {
  width: 100%;
  min-width: 0;
}

.sheet-form-body {
  padding: 4px 0;
}

.sheet-form-empty {
  color: var(--sheet-text-muted, #999);
  font-size: 13px;
  padding: 12px 0;
}
</style>
