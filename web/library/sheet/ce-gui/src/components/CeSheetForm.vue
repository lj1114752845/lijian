<script setup lang="ts">
/**
 * CeSheetForm — 填写 / 预览
 * Engine 单真源；CE 文档管版式；conceptId = SheetItem.code
 * TableSheet：host.tableSheet 存在时由 CeFormTableSheetRuntime 编排（表内加行 / subSheets）
 */
import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import Editor from '@hufe921/canvas-editor'
import {
  assertCeConceptAlignment,
  CeSheetBridge,
  ceFormControlOption,
  ceFormModeRule,
  ceInvisibleBracketControlOption,
  clonePlainCeDocument,
  withCeFormLockedTables,
  withCeInvisibleBrackets,
  applyPreviewUnderlinePolicy,
  type CeConceptAlignment,
  type TableSheetDataSource,
} from '@sheet/core'
import {
  SheetEngine,
  sanitizeConfigForCe,
  type ApiExecutor,
  type ConfirmHandler,
  type CrossSheetData,
  type RecordData,
  type ServerSqlExecutor,
  type SheetConfigData,
  type SheetInteractionMode,
} from '@sheet/core'

import { createCanvasEditorHandle, type CanvasEditorInstance } from '../adapter/createCanvasEditorHandle'
import { previewMarginIndicatorColor } from '../ce/previewMarginIndicator'
import { CeFormTableSheetRuntime } from '../tableSheet/formRuntime'
import '../styles/ce-shell.css'

export interface CeSheetFormHost {
  confirm?: ConfirmHandler
  api?: ApiExecutor
  serverSql?: ServerSqlExecutor
  crossSheetData?: CrossSheetData
  /** TableSheet 子文书按需加载；缺省则跳过表内编排 */
  tableSheet?: TableSheetDataSource
}

/** CE 编辑器呈现：form=填写；readonly=只读表单；print=纸面预览（须独立实例） */
export type CePresentation = 'form' | 'readonly' | 'print'

const props = withDefaults(
  defineProps<{
    /** Sheet 模板配置（逻辑；含 items） */
    config: SheetConfigData
    /** CE 文档（版式）；通常为 editor.getValue().data */
    document: unknown
    /** 有则 importJSON；无则 createData */
    record?: RecordData | null
    operator?: { code?: string | null; name?: string | null }
    patientId?: string | null
    visitId?: string | null
    /** $Param.* 注入；换病人时须更新 */
    externalParams?: Record<string, unknown>
    host?: CeSheetFormHost
    /** edit=填写；readonly/disabled=预览锁写 */
    interactionMode?: SheetInteractionMode
    /**
     * CE 呈现模式。默认随 interactionMode（非 edit → readonly）。
     * `print` 须单独挂载实例：先在 form 同步值，再切 print；勿与填写态同一实例互切。
     */
    cePresentation?: CePresentation
    /** 编辑器额外 options（透传 CE；纸张尺寸默认不设，沿用 CE A4） */
    editorOptions?: Record<string, unknown>
    /**
     * 分页后纸张垂直间距（px）。默认 28（比 CE 自带 20 更易辨认）。
     * 若 editorOptions.pageGap 也传，以 editorOptions 为准。
     * 变更后需 reload / 重建组件才生效（不在 watch 列表里）。
     */
    pageGap?: number
  }>(),
  {
    record: null,
    operator: undefined,
    patientId: null,
    visitId: null,
    externalParams: undefined,
    host: undefined,
    interactionMode: 'edit',
    cePresentation: undefined,
    editorOptions: undefined,
    pageGap: 28,
  },
)

const emit = defineEmits<{
  ready: [
    api: {
      registerParams: (params: Record<string, unknown>) => Promise<void>
      clearExternalParams: () => Promise<void>
      exportJSON: (options?: { changedOnly?: boolean }) => Promise<RecordData>
      validateAll: () => Promise<{ valid: boolean; errors: Record<string, string[]> }>
      getAlignment: () => CeConceptAlignment | null
      getDataBag: () => Record<string, unknown>
    },
  ]
  recordChange: [data: RecordData]
  scoreChange: [score: number | null]
  alignment: [result: CeConceptAlignment]
  message: [type: 'success' | 'error', message: string]
  /** 字段值变更（引擎即时发出，与 CE 纸面回写同步） */
  fieldChange: [
    fieldCode: string,
    value: string | null,
    text: string | null,
    additionalText: string | null,
  ]
  /** `$Data` 属性变更（含 TableSheet 列投影 `$Data.表项.列码`） */
  dataChange: [sourceCode: string, prop: string, value: unknown]
}>()

const editorHost = ref<HTMLDivElement | null>(null)
const loading = ref(false)
const ready = ref(false)
const alignment = shallowRef<CeConceptAlignment | null>(null)

const engine = shallowRef<SheetEngine | null>(null)
let editorInst: CanvasEditorInstance | null = null
/** 同一 Editor 只包一个 handle：表内录入态 / 焦点拉回挂在此实例上 */
let editorHandle: ReturnType<typeof createCanvasEditorHandle> | null = null
let bridge: CeSheetBridge | null = null
let tableSheetRuntime: CeFormTableSheetRuntime | null = null
let unsubEngine: (() => void) | null = null
let loadGen = 0
/** recordChange 异步导出序号：只 emit 最新一次，避免快改乱序覆盖 */
let recordChangeGen = 0

const isPreview = computed(
  () =>
    props.interactionMode === 'readonly' ||
    props.interactionMode === 'disabled' ||
    props.cePresentation === 'readonly' ||
    props.cePresentation === 'print',
)

function resolveCePresentation(
  mode: SheetInteractionMode | undefined,
  explicit?: CePresentation,
): CePresentation {
  if (explicit) return explicit
  return isPreviewMode(mode) ? 'readonly' : 'form'
}

function destroyRuntime(): void {
  unsubEngine?.()
  unsubEngine = null
  tableSheetRuntime?.destroy()
  tableSheetRuntime = null
  bridge?.unbind()
  bridge = null
  editorHandle = null
  editorInst?.destroy()
  editorInst = null
  engine.value = null
  ready.value = false
}

function composeExportSync(options?: { changedOnly?: boolean }): RecordData {
  if (!engine.value) throw new Error('[CeSheetForm] not ready')
  const parent = engine.value.exportJSON(options)
  return tableSheetRuntime ? tableSheetRuntime.composeExport(parent, options) : parent
}

/** 导出前等在途 `$Data` 列投影，避免父单公式读旧袋 */
async function composeExport(options?: { changedOnly?: boolean }): Promise<RecordData> {
  await tableSheetRuntime?.awaitProjections()
  return composeExportSync(options)
}

async function validateAllMerged(): Promise<{
  valid: boolean
  errors: Record<string, string[]>
}> {
  if (!engine.value) throw new Error('[CeSheetForm] not ready')
  await tableSheetRuntime?.awaitProjections()
  // 父引擎不验 TableSheet 表内列必填；有 runtime 时合并 validateChildren
  const parent = await engine.value.validateAll()
  if (!tableSheetRuntime) return parent
  const child = await tableSheetRuntime.validateChildren()
  return {
    valid: parent.valid && child.valid,
    errors: { ...parent.errors, ...child.errors },
  }
}

async function boot(): Promise<void> {
  const gen = ++loadGen
  destroyRuntime()
  if (!editorHost.value) return

  loading.value = true
  try {
    const cleaned = sanitizeConfigForCe(props.config)
    const eng = new SheetEngine({
      confirm: props.host?.confirm,
      api: props.host?.api,
      serverSql: props.host?.serverSql,
      crossSheetData: props.host?.crossSheetData,
      tableSheet: props.host?.tableSheet,
      operator: props.operator,
      interactionMode: props.interactionMode ?? 'edit',
    })
    eng.loadConfig(cleaned)
    if (props.externalParams) {
      await eng.setExternalParams(props.externalParams)
    }

    // 填写/预览：脱 Proxy → 锁表格工具 → 零宽括号
    const data = withCeInvisibleBrackets(
      withCeFormLockedTables(clonePlainCeDocument(props.document)),
    ) as never
    // 纸张尺寸沿用 CE 默认 A4；pageGap 可单独传，editorOptions 可覆盖
    const hostControl =
      (props.editorOptions?.control as Record<string, unknown> | undefined) ?? null
    const preview =
      isPreviewMode(props.interactionMode) ||
      props.cePresentation === 'readonly' ||
      props.cePresentation === 'print'
    // 填写：只读控件灰底；预览/纸面：零宽括号（见 applyInteractionPresentation）
    // modeRule.form.controlDeletableDisabled：空控件按删除不得整控件移除
    const hostModeRule =
      (props.editorOptions?.modeRule as Record<string, unknown> | undefined) ?? null
    // 页眉区（doc.header）由版式定义，填写/预览/打印三态一律禁编辑，
    // 避免护士点到页面顶部误改页眉；仅设计器允许编辑。
    const hostHeader =
      (props.editorOptions?.header as Record<string, unknown> | undefined) ?? null
    const marginIndicatorColor = previewMarginIndicatorColor(preview)
    const editorOpts: Record<string, unknown> = {
      ...(props.pageGap != null ? { pageGap: props.pageGap } : {}),
      ...(clonePlainCeDocument(props.editorOptions ?? {}) as Record<string, unknown>),
      control: preview
        ? ceInvisibleBracketControlOption(hostControl)
        : ceFormControlOption(hostControl),
      modeRule: ceFormModeRule(hostModeRule),
      header: { ...(hostHeader ?? {}), editable: false },
      // 预览/只读/打印隐藏页边距 L 角标；填写态保留
      ...(marginIndicatorColor ? { marginIndicatorColor } : {}),
    }
    const inst = new Editor(editorHost.value, data, editorOpts) as unknown as CanvasEditorInstance
    if (gen !== loadGen) {
      inst.destroy()
      return
    }
    editorInst = inst
    editorHandle = createCanvasEditorHandle(inst)
    const handle = editorHandle

    if (props.record) {
      await eng.importJSON(props.record)
    } else {
      await eng.createData(cleaned.code, props.patientId, props.visitId)
    }
    // await 后若已被新一轮 boot / unmount 取代：只清仍指向本轮的实例
    if (gen !== loadGen) {
      if (editorInst === inst) destroyRuntime()
      return
    }

    engine.value = eng

    // TableSheet：按文档内已插入的表加载行并重画（须在父桥之前，避免 push 后整表被换掉）
    const ds = props.host?.tableSheet
    if (ds) {
      const includeAddRow =
        !isPreviewMode(props.interactionMode) && props.cePresentation !== 'print'
      const ts = new CeFormTableSheetRuntime(
        () => engine.value,
        () => editorHandle,
        ds,
        {
          patientId: props.patientId,
          visitId: props.visitId,
          externalParams: props.externalParams,
          operator: props.operator,
          interactionMode: props.interactionMode ?? 'edit',
          includeAddRow,
        },
      )
      // 快照自带 subSheets（纸面预览=当前填写态投影）：预载命中不请求后端
      await ts.mount(cleaned, props.record?.subSheets)
      if (gen !== loadGen) {
        ts.destroy()
        if (editorInst === inst) destroyRuntime()
        return
      }
      tableSheetRuntime = ts
    }

    applyInteractionPresentation(
      eng,
      handle,
      cleaned.extProperties,
      props.interactionMode,
      props.cePresentation,
    )
    tableSheetRuntime?.pushChildren()

    const align = assertCeConceptAlignment(cleaned, handle.getControlList(), {
      document: handle.getDocument(),
    })
    alignment.value = align
    emit('alignment', align)

    unsubEngine = eng.subscribe({
      onRecordChange: (rec) => {
        if (!rec) return
        const seq = ++recordChangeGen
        void composeExport()
          .then((data) => {
            if (seq !== recordChangeGen) return
            emit('recordChange', data)
          })
          .catch(() => {
            // 卸载/重 boot 在途导出失败：静默丢弃，避免未处理拒绝
          })
      },
      onFieldChange: (code, value, text, additionalText) => {
        emit('fieldChange', code, value, text, additionalText)
      },
      onScoreChange: (s) => emit('scoreChange', s),
      onMessage: (type, message) => emit('message', type, message),
      onDataChange: (source, prop, value) => emit('dataChange', source, prop, value),
    })

    ready.value = true
    emit('ready', {
      registerParams: async (params) => {
        await eng.setExternalParams(params)
        await tableSheetRuntime?.setExternalParams(params)
      },
      clearExternalParams: () => eng.clearExternalParams(),
      exportJSON: (options) => composeExport(options),
      validateAll: () => validateAllMerged(),
      getAlignment: () => alignment.value,
      getDataBag: () => eng.getDataBag(),
    })
  } catch (e) {
    // 子表 loadConfig/loadRecords 等抛错不得静默空白：上报宿主提示（旧版无 catch → 未处理拒绝+表单空白）
    if (gen === loadGen) {
      emit('message', 'error', e instanceof Error ? e.message : String(e))
    }
  } finally {
    if (gen === loadGen) loading.value = false
  }
}

function isPreviewMode(mode: SheetInteractionMode | undefined): boolean {
  return mode === 'readonly' || mode === 'disabled'
}

/**
 * 交互模式软切换：只改引擎锁写 + CE form/readonly/print + bridge 呈现。
 *
 * `print` 仅用于独立实例（如侧栏抽屉）：form 下 pushAll → 下划线策略 → 切 print；
 * 切 print 后勿再 setControlProperties，否则 zip 会把 radio/checkbox 压成纯文本。
 *
 * 填写态同一实例禁止软切到 print；禁止因 mode 变化整表 boot（record=null 会误 createData）。
 */
function applyInteractionPresentation(
  eng: SheetEngine,
  handle: ReturnType<typeof createCanvasEditorHandle>,
  ext: SheetConfigData['extProperties'],
  mode: SheetInteractionMode | undefined,
  cePres?: CePresentation,
): void {
  const preview = isPreviewMode(mode)
  const presentation = resolveCePresentation(mode, cePres)
  eng.setInteractionMode(mode ?? 'edit')

  // 同步 options.control 底色策略（CE updateOptions）
  const hostControl =
    (props.editorOptions?.control as Record<string, unknown> | undefined) ?? null
  const useInvisibleBrackets =
    preview || presentation === 'print' || presentation === 'readonly'
  const controlOpt = useInvisibleBrackets
    ? ceInvisibleBracketControlOption(hostControl)
    : ceFormControlOption(hostControl)
  const hostModeRule =
    (props.editorOptions?.modeRule as Record<string, unknown> | undefined) ?? null
  const inst = editorInst as CanvasEditorInstance | null
  if (inst && typeof inst.command.updateOptions === 'function') {
    const marginIndicatorColor = previewMarginIndicatorColor(preview || presentation === 'print')
    inst.command.updateOptions({
      control: controlOpt,
      modeRule: ceFormModeRule(hostModeRule),
      // 归档/只读软切换同步隐藏页边距 L 角标
      ...(marginIndicatorColor ? { marginIndicatorColor } : {}),
    })
  }

  bridge?.unbind()
  const b = new CeSheetBridge(eng, handle, {
    previewPresentation: preview || presentation === 'print',
  })
  b.bind()

  if (presentation === 'print') {
    handle.setEditorMode('form')
    b.pushAll()
    applyPreviewUnderlinePolicy(handle, ext)
    handle.setEditorMode('print')
  } else {
    handle.setEditorMode(presentation === 'readonly' ? 'readonly' : 'form')
    b.pushAll()
    if (preview) applyPreviewUnderlinePolicy(handle, ext)
  }
  bridge = b
}

watch(
  () =>
    [
      props.config,
      props.document,
      props.patientId,
      props.visitId,
    ] as const,
  () => {
    void boot()
  },
  { flush: 'post' },
)

/**
 * record 不进 boot watch：宿主快照 formRecord（暂存/预览）不应整表重建。
 * 换底稿请改 :key（评估页 formKey / 历史打开已这样做）。
 */
watch(
  () => [props.interactionMode, props.cePresentation] as const,
  ([mode]) => {
    if (!ready.value || !engine.value || !editorHandle) return
    if (props.cePresentation === 'print') return
    applyInteractionPresentation(
      engine.value,
      editorHandle,
      sanitizeConfigForCe(props.config).extProperties,
      mode,
      props.cePresentation,
    )
    // 10-H2：归档/只读软切换同步表格加删行锁（构造期 ctx 不跟随切换）
    tableSheetRuntime?.setInteractionMode(mode ?? 'edit')
    tableSheetRuntime?.pushChildren()
  },
)

watch(
  () => props.externalParams,
  (p) => {
    if (!ready.value || !engine.value || !p) return
    void engine.value.setExternalParams(p)
    void tableSheetRuntime?.setExternalParams(p)
  },
  { deep: true },
)

watch(
  () => props.host,
  (h) => {
    engine.value?.setHost({
      confirm: h?.confirm,
      api: h?.api,
      serverSql: h?.serverSql,
      crossSheetData: h?.crossSheetData,
      tableSheet: h?.tableSheet,
      operator: props.operator,
      interactionMode: props.interactionMode,
    })
  },
  { deep: true },
)

watch(
  editorHost,
  (el) => {
    if (el) void boot()
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  loadGen += 1
  destroyRuntime()
})

defineExpose({
  get engine() {
    return engine.value
  },
  get ready() {
    return ready.value
  },
  get alignment() {
    return alignment.value
  },
  exportJSON: (options?: { changedOnly?: boolean }) => composeExport(options),
  validateAll: () => validateAllMerged(),
  clearChanged: () => engine.value?.clearChanged(),
  reload: () => boot(),
})

</script>

<template>
  <!-- 填写态：宽高随纸张自适应；桌面底/滚动/居中由宿主 DOM 负责 -->
  <div class="sheet-ce-shell" :class="{ 'sheet-ce-shell--form': !isPreview }">
    <div v-if="$slots.toolbar" class="sheet-ce-shell__toolbar">
      <slot
        name="toolbar"
        :ready="ready"
        :loading="loading"
        :engine="engine"
        :config="config"
      />
    </div>
    <div class="sheet-ce-shell__body">
      <div class="sheet-ce-shell__editor">
        <div class="sheet-ce-shell__paper">
          <div ref="editorHost" class="sheet-ce-shell__editor-host" />
        </div>
        <div v-if="loading" class="sheet-ce-shell__loading">加载中…</div>
      </div>
    </div>
    <div
      v-if="cePresentation !== 'print' && alignment && (alignment.orphanInCe.length || alignment.missingInCe.length)"
      class="sheet-ce-shell__status"
    >
      对齐：缺失 {{ alignment.missingInCe.length }} / CE多余 {{ alignment.orphanInCe.length }}
    </div>
  </div>
</template>
