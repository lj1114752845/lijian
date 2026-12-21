<script setup lang="ts">
/**
 * CeSheetDesigner — 配置态
 * CE 管版式；宿主通过插槽把 SheetItem 挂到当前选中控件（conceptId = item.code）。
 *
 * 必传 / 常用入参：
 * - config：Sheet 模板（含 items）；侧栏默认从此取 SheetItem
 * - items：可选覆盖 config.items（未传则用 config.items）
 * - document (v-model)：CE 文档
 * - 纸张尺寸：不强制设置（CE 默认即为 A4≈794×1123）；需自定义时经 editorOptions 传入
 *
 * 插槽（均可选；未传时用内置默认）：
 * - toolbar：顶栏（无默认，不传则不渲染）
 * - item-rail：左侧字段列表（默认：可点插入 / 已插入禁用）
 * - item-panel：右侧控件版式属性（默认：占位/宽/下划线等）
 * - overlay：sideWidth=0 且无 item-panel 时，把 panelCtx 交给宿主自排
 *
 * item-panel / 默认暴露的绑定 API：
 * - bindItem(code)          把选中控件 conceptId 设为该字段码
 * - unbind()                清空选中控件 conceptId
 * - insertItem(item)        在光标处插入与 SheetItem 类型匹配的 CE 控件并带上 conceptId
 * - selectItemInList(code)  仅 UI 高亮（配合 item-rail）
 * - childSheetSource        子文书 search + 按需 loadConfig
 */
import { computed, onBeforeUnmount, reactive, ref, shallowRef, watch } from 'vue'
import Editor from '@hufe921/canvas-editor'
import { NScrollbar } from 'naive-ui'

import {
  assertCeConceptAlignment,
  buildInsertPayloadForItem,
  buildTableSheetHeaderElement,
  ceLayoutPlaceholder,
  clonePlainCeDocument,
  designRequiredPrefix,
  EMPTY_HEADER_LINE,
  hasHeaderArea,
  setHeaderArea,
  isTableSheetControlType,
  readChildSheetCode,
  stripRequiredMark,
  tableSheetColumnsFromConfig,
  readTableSheetColgroupFromDocument,
  readTableSheetWidth,
  toFlag,
  withFillPlaceholder,
  withCeDesignerEditableTables,
  CE_REQUIRED_BRACKET_COLOR,
  type CeConceptAlignment,
  type CeControlLayoutProps,
  type CeControlSnapshot,
  type CeEditorHandle,
  type ChildSheetSource,
  type ItemExtPropertiesData,
  type SheetConfigData,
} from '@sheet/core'
import type { SheetItemData } from '@sheet/core'
import { isCeBindableControlType } from '@sheet/core'

import { createCanvasEditorHandle, type CanvasEditorInstance } from '../adapter/createCanvasEditorHandle'
import { replaceTableSheetInDocument } from '../tableSheet/formRuntime'
import { installTableSheetStructureGuard } from '../tableSheet/guardStructureCommands'
import CeDesignerFormatBar from './CeDesignerFormatBar.vue'
import CeDesignerItemRail from './CeDesignerItemRail.vue'
import CeDesignerItemPanel from './CeDesignerItemPanel.vue'
import '../styles/ce-shell.css'

const props = withDefaults(
  defineProps<{
    /** CE 文档 v-model */
    document?: unknown
    /**
     * Sheet 模板配置。侧栏 SheetItem、对齐校验优先读这里的 items。
     * 宿主至少应传 config（或单独传 items），否则左侧列表为空。
     */
    config?: SheetConfigData | null
    /**
     * 覆盖 config.items；未传时用 config.items。
     * 与 config 二选一即可；都传时以本 prop 为准。
     */
    items?: SheetItemData[]
    editorOptions?: Record<string, unknown>
    /** 侧栏宽度 px；0 表示不渲染侧栏容器（宿主可自排） */
    sideWidth?: number
    /** 是否显示内置排版条（加粗/表格等）；默认 true */
    showFormatBar?: boolean
    /**
     * 排版条是否显示「页眉 / 正文」区切换。
     * 仅文书版式需要（页眉由版式自带）；床位卡等布局不要开。
     */
    showZoneSwitch?: boolean
    /**
     * 分页后纸张垂直间距（px）。默认 28（比 CE 自带 20 更易辨认）。
     * 若 editorOptions.pageGap 也传，以 editorOptions 为准。
     */
    pageGap?: number
    /**
     * TableSheet 子文书源：search(code/name) + loadConfig(选中后再拉完整配置)。
     * 勿整包传入完整 SheetConfigData（文书量大时只传列表检索能力）。
     */
    childSheetSource?: ChildSheetSource | null
  }>(),
  {
    document: () => [],
    config: null,
    items: undefined,
    editorOptions: undefined,
    sideWidth: 320,
    showFormatBar: true,
    showZoneSwitch: false,
    pageGap: 28,
    childSheetSource: null,
  },
)

const emit = defineEmits<{
  'update:document': [data: unknown]
  ready: [api: DesignerApi]
  controlSelect: [payload: { conceptId: string | null; control: CeControlSnapshot | null }]
  /** SheetItem 属性被右侧面板修改（TableSheet 等） */
  itemChange: [payload: { code: string; item: SheetItemData }]
  bind: [payload: { conceptId: string; item: SheetItemData }]
  unbind: [payload: { previousConceptId: string | null }]
  alignment: [result: CeConceptAlignment]
}>()

export interface DesignerApi {
  insertItem: (item: SheetItemData) => boolean | Promise<boolean>
  bindItem: (code: string) => boolean
  unbind: () => boolean
  setMinWidth: (px: number | null) => boolean
  setLayoutProps: (props: CeControlLayoutProps) => boolean
  getDocument: () => unknown
  setDocument: (data: unknown) => void
  getSelected: () => CeControlSnapshot | null
  getAlignment: () => CeConceptAlignment
  focusControl: (conceptId: string) => void
}

const editorHost = ref<HTMLDivElement | null>(null)
const ready = ref(false)
let handle: CeEditorHandle | null = null
/** 供排版条直接调 CE command */
const editorInst = shallowRef<CanvasEditorInstance | null>(null)
let unsubFocus: (() => void) | null = null
let unsubDoc: (() => void) | null = null
let docTimer: ReturnType<typeof setTimeout> | null = null
/** 配置态正在给占位控件上锁，避免 setControlProperties 触发文档回环 */
let lockingPlaceholders = false
/** 正在把 CE 文档同步给父级，避免 watch(document) 再 setDocument 打掉光标 */
let syncingFromEditor = false
/** insertTableSheet await 间隙防重复插入 */
let insertingTableSheet = false
/** 最近一次从编辑器 emit 出去的 JSON，用于跳过回环 */
let lastEmittedDocJson = ''

const selected = shallowRef<CeControlSnapshot | null>(null)
/** 选中的 TableSheet 父项 code（点表格时；与 selected 控件互斥） */
const selectedTableCode = ref<string | null>(null)
const highlightedCode = ref<string | null>(null)
/** 版式变更计数：驱动 alignment 依赖 handle.getControlList() 重算 */
const layoutRev = ref(0)
/** item 字段变更计数：驱动 boundItem / 面板重算 */
const itemRev = ref(0)

/** 侧栏 / 插入 / 对齐用的 SheetItem 列表：items 覆盖 > config.items */
const sheetItems = computed<SheetItemData[]>(() => {
  if (props.items != null) return props.items
  return props.config?.items ?? []
})

const itemByCode = computed(() => {
  const map = new Map<string, SheetItemData>()
  for (const it of sheetItems.value) map.set(it.code, it)
  return map
})

const boundItem = computed(() => {
  void itemRev.value
  const id = selected.value?.conceptId?.trim() || selectedTableCode.value?.trim()
  if (!id) return null
  return itemByCode.value.get(id) ?? null
})

const alignment = computed(() => {
  void layoutRev.value
  const controls = handle?.getControlList() ?? []
  const items = sheetItems.value
  const doc = handle?.getDocument?.() ?? props.document
  const opts = { document: doc }
  if (props.config) {
    return assertCeConceptAlignment({ ...props.config, items }, controls, opts)
  }
  return assertCeConceptAlignment(
    {
      code: '_designer',
      name: '_designer',
      items,
    },
    controls,
    opts,
  )
})

const panelCtx = reactive({
  get conceptId() {
    return selected.value?.conceptId?.trim() || selectedTableCode.value?.trim() || null
  },
  get control() {
    return selected.value
  },
  get boundItem() {
    return boundItem.value
  },
  get items() {
    return sheetItems.value
  },
  get config() {
    return props.config
  },
  get alignment() {
    return alignment.value
  },
  get childSheetSource() {
    return props.childSheetSource
  },
  get isTableSheet() {
    const ct = boundItem.value?.controlType
    return ct != null && isTableSheetControlType(ct)
  },
  bindItem,
  unbind,
  insertItem,
  selectItemInList,
  setMinWidth,
  setLayoutProps,
  patchItem,
})

const railCtx = reactive({
  get items() {
    return sheetItems.value
  },
  get config() {
    return props.config
  },
  get highlightedCode() {
    return highlightedCode.value
  },
  get alignment() {
    return alignment.value
  },
  get childSheetSource() {
    return props.childSheetSource
  },
  insertItem,
  bindItem,
  selectItemInList,
})

/** 本会话已按需加载的子文书完整配置（勿要求宿主预传） */
const childConfigCache = new Map<string, SheetConfigData>()
const childConfigLoading = new Map<string, Promise<SheetConfigData>>()

async function resolveChildConfig(sheetCode: string): Promise<SheetConfigData | null> {
  const code = sheetCode.trim()
  if (!code) return null
  const hit = childConfigCache.get(code)
  if (hit) return hit
  const src = props.childSheetSource
  if (!src) return null
  let pending = childConfigLoading.get(code)
  if (!pending) {
    pending = Promise.resolve(src.loadConfig(code))
      .then((cfg) => {
        if (!cfg?.code || !Array.isArray(cfg.items)) {
          throw new Error(`[CeSheetDesigner] loadConfig invalid for ${code}`)
        }
        childConfigCache.set(code, cfg)
        return cfg
      })
      .finally(() => {
        childConfigLoading.delete(code)
      })
    childConfigLoading.set(code, pending)
  }
  try {
    return await pending
  } catch (e) {
    console.warn(e)
    return null
  }
}

let unsubRange: (() => void) | null = null

function destroy(): void {
  if (docTimer) clearTimeout(docTimer)
  docTimer = null
  unsubFocus?.()
  unsubFocus = null
  unsubDoc?.()
  unsubDoc = null
  unsubRange?.()
  unsubRange = null
  handle?.destroy()
  handle = null
  editorInst.value = null
  lockingPlaceholders = false
  syncingFromEditor = false
  lastEmittedDocJson = ''
  ready.value = false
  selected.value = null
  selectedTableCode.value = null
  layoutRev.value = 0
  childConfigCache.clear()
  childConfigLoading.clear()
}

function flushDocument(): void {
  if (!handle) return
  layoutRev.value += 1
  const doc = stripEmptyHeader(handle.getDocument())
  try {
    lastEmittedDocJson = JSON.stringify(doc ?? [])
  } catch {
    lastEmittedDocJson = ''
  }
  syncingFromEditor = true
  emit('update:document', doc)
  emit('alignment', alignment.value)
  // 下一拍再允许外部 document watch，避免同拍回灌
  queueMicrotask(() => {
    syncingFromEditor = false
  })
}

/**
 * 空页眉不落库：header 哪怕只有空行也会占一行高度，把正文整体下移。
 * 用户点了「页眉」却没填内容时最常见，此处统一兜掉。
 */
function stripEmptyHeader(doc: unknown): unknown {
  if (doc == null || typeof doc !== 'object' || Array.isArray(doc)) return doc
  const o = doc as Record<string, unknown>
  if (!Array.isArray(o.header) || hasHeaderArea(o)) return doc
  const out = { ...o }
  delete out.header
  return out
}

/**
 * 切换编辑区（排版条「页眉 / 正文」）。
 *
 * 页眉不存在时先补**一个空段落**再跳入：空页眉高度为 0，CE 既点不出光标、
 * 切区后 range 又是 -1（键盘输入会被丢弃），没有可编辑内容就根本无法新增页眉。
 *
 * 这里**只给结构、不给内容**：默认页眉（写哪些字段、多大字号）是各业务的口径，
 * 由宿主自己往 `doc.header` 里写，库不预置。用户没填内容的话
 * `stripEmptyHeader` 保存时会丢掉这个空段落，不会落库。
 */
function requestZone(zone: 'header' | 'main'): void {
  if (!handle) return
  if (zone === 'header' && !hasHeaderArea(handle.getDocument())) {
    try {
      handle.setDocument(setHeaderArea(handle.getDocument(), [{ ...EMPTY_HEADER_LINE }]))
    } catch (e) {
      console.warn('[ce] 初始化页眉区失败', e)
    }
  }
  handle.setZone?.(zone)
}

function scheduleDocumentEmit(): void {
  if (docTimer) clearTimeout(docTimer)
  docTimer = setTimeout(() => {
    docTimer = null
    flushDocument()
  }, 120)
}

/** 仅刷新左侧对齐（已插入/未插入），不改版式、不碰光标 */
function refreshAlignmentSoon(): void {
  layoutRev.value += 1
  scheduleDocumentEmit()
}

function itemIsRequired(item: SheetItemData | null | undefined): boolean {
  return toFlag(item?.extProperties?.Required) === 1
}

/** 配置态：占位控件只作版式锚点，禁止填写（正文仍可排版）；必填字段 prefix 带红星 */
function lockPlaceholderControls(): void {
  if (!handle || lockingPlaceholders) return
  const updates = handle
    .getControlList()
    .map((c) => {
      const id = c.conceptId?.trim()
      const item = id ? itemByCode.value.get(id) : null
      const name = item?.caption || item?.code || id || '未挂字段'
      const placeholder = ceLayoutPlaceholder(name)
      const required = itemIsRequired(item)
      const prefix = designRequiredPrefix(required)
      const preText = stripRequiredMark(c.preText)
      if (
        c.disabled === true &&
        c.placeholder === placeholder &&
        (c.preText ?? '') === preText &&
        (c.prefix ?? '') === prefix
      ) {
        return null
      }
      return {
        ...(c.id ? { id: c.id } : {}),
        ...(c.conceptId ? { conceptId: c.conceptId } : {}),
        properties: { disabled: true, placeholder, prefix, preText },
      }
    })
    .filter((u): u is NonNullable<typeof u> => !!u && !!(u.id || u.conceptId))
  if (updates.length === 0) return
  lockingPlaceholders = true
  try {
    handle.setControlProperties(updates)
  } finally {
    // CE setControlProperties 可能同步触发 contentChange；延后解锁标志
    queueMicrotask(() => {
      lockingPlaceholders = false
    })
  }
}

function bindItem(code: string): boolean {
  if (!handle || !selected.value) return false
  const item = itemByCode.value.get(code)
  if (!item) return false
  if (!isCeBindableControlType(item.controlType)) return false
  const targetId = selected.value.id
  handle.setControlProperties([
    {
      ...(targetId ? { id: targetId } : { conceptId: selected.value.conceptId ?? undefined }),
      properties: {
        conceptId: item.code,
        placeholder: ceLayoutPlaceholder(item.caption || item.code),
        disabled: true,
        prefix: designRequiredPrefix(itemIsRequired(item)),
        preText: stripRequiredMark(selected.value.preText),
        extension: withFillPlaceholder(selected.value.extension, '请输入'),
      },
    },
  ])
  selected.value = {
    ...selected.value,
    conceptId: item.code,
    placeholder: '请输入',
    preText: stripRequiredMark(selected.value.preText),
    extension: withFillPlaceholder(selected.value.extension, '请输入'),
  }
  emit('bind', { conceptId: item.code, item })
  scheduleDocumentEmit()
  return true
}

function unbind(): boolean {
  if (!handle || !selected.value) return false
  const prev = selected.value.conceptId ?? null
  const targetId = selected.value.id
  handle.setControlProperties([
    {
      ...(targetId ? { id: targetId } : { conceptId: prev ?? undefined }),
      properties: {
        conceptId: '',
        disabled: true,
        placeholder: ceLayoutPlaceholder('未挂字段'),
        prefix: designRequiredPrefix(false),
        preText: stripRequiredMark(selected.value.preText),
      },
    },
  ])
  selected.value = {
    ...selected.value,
    conceptId: null,
    preText: stripRequiredMark(selected.value.preText),
  }
  emit('unbind', { previousConceptId: prev })
  scheduleDocumentEmit()
  return true
}

async function insertItem(item: SheetItemData): Promise<boolean> {
  if (!handle) return false
  // 已挂到版式的字段 / 表禁止再插
  if (!alignment.value.missingInCe.includes(item.code)) return false

  if (isTableSheetControlType(item.controlType)) {
    return insertTableSheet(item)
  }

  const payload = buildInsertPayloadForItem({
    code: item.code,
    caption: item.caption,
    controlType: item.controlType,
    options: item.options?.map((o) => ({ value: o.value, text: o.text })) ?? null,
    disabled: true,
    required: itemIsRequired(item),
  })
  if (!payload) return false
  handle.insertControl(payload)
  lockPlaceholderControls()
  highlightedCode.value = item.code
  layoutRev.value += 1
  scheduleDocumentEmit()
  return true
}

/** 配置态：按需 loadConfig 后插入仅表头的 TableSheet */
async function insertTableSheet(item: SheetItemData): Promise<boolean> {
  if (!handle || insertingTableSheet) return false
  // await 前先占位，避免连点插两张同码表
  if (!alignment.value.missingInCe.includes(item.code)) return false
  insertingTableSheet = true
  try {
    const childCode = readChildSheetCode(item)
    if (!childCode) return false
    const childCfg = await resolveChildConfig(childCode)
    if (!childCfg) return false
    const columns = tableSheetColumnsFromConfig(childCfg)
    if (columns.length === 0) return false
    // await 后再次确认仍缺该表
    if (!alignment.value.missingInCe.includes(item.code)) return false

    const tableWidth = readTableSheetWidth(item)
    const table = buildTableSheetHeaderElement({
      columns: columns.map((c) => ({ code: c.code, caption: c.caption })),
      // 空宽度 = 铺满表单内容区；有值则按总宽均分列
      ...(tableWidth != null ? { contentWidth: tableWidth } : {}),
      tableExtension: {
        parentItemCode: item.code,
        childSheetCode: childCode,
      },
    })

    // 与普通字段 insertControl 一致：插在当前光标，禁止 setDocument+push 到文末
    const title = item.caption?.trim() || item.code
    if (typeof handle.insertElementList !== 'function') {
      throw new Error('[CeSheetDesigner] 编辑器不支持 insertElementList')
    }
    handle.insertElementList([
      { value: '\n' },
      { value: `【${title}】` },
      { value: '\n' },
      table,
    ])
    selectTableSheet(item.code)
    layoutRev.value += 1
    scheduleDocumentEmit()
    return true
  } finally {
    insertingTableSheet = false
  }
}

function selectItemInList(code: string | null): void {
  highlightedCode.value = code
}

function selectTableSheet(parentItemCode: string): void {
  const code = parentItemCode.trim()
  if (!code) return
  const item = itemByCode.value.get(code)
  if (!item || !isTableSheetControlType(item.controlType)) return
  selected.value = null
  selectedTableCode.value = code
  highlightedCode.value = code
  emit('controlSelect', { conceptId: code, control: null })
}

/**
 * 右侧面板改 SheetItem（TableSheet：标题 / 必填 / 子文书 / 宽度）。
 * 有意直接 mutate 当前 items 引用以便立刻 rebuild 表头；宿主勿假设深拷贝隔离，应以 itemChange 为准回写。
 */
async function patchItem(
  code: string,
  patch: {
    caption?: string
    extProperties?: Partial<ItemExtPropertiesData>
  },
): Promise<boolean> {
  const item = itemByCode.value.get(code.trim())
  if (!item) return false

  const prevChild = readChildSheetCode(item)
  const prevWidth = readTableSheetWidth(item)
  if (patch.caption != null) item.caption = String(patch.caption)
  if (patch.extProperties) {
    item.extProperties = {
      ...(item.extProperties ?? {}),
      ...patch.extProperties,
    }
  }
  itemRev.value += 1
  emit('itemChange', { code: item.code, item })

  if (isTableSheetControlType(item.controlType) && handle) {
    const nextChild = readChildSheetCode(item)
    const nextWidth = readTableSheetWidth(item)
    const childChanged = !!nextChild && nextChild !== prevChild
    const widthChanged = nextWidth !== prevWidth
    if (childChanged || widthChanged) {
      // 改宽：按新总宽均分；换子文书会按需 loadConfig 后重建表头
      await rebuildTableSheetHeader(item, { preserveColgroup: childChanged && !widthChanged })
    } else if (patch.caption != null) {
      syncTableSheetTitleInDocument(item.code, item.caption)
    }
  }
  return true
}

/** 配置态：按当前子文书 / 宽度重建表头（子配置按需加载） */
async function rebuildTableSheetHeader(
  item: SheetItemData,
  opts?: { preserveColgroup?: boolean },
): Promise<void> {
  if (!handle) return
  const childCode = readChildSheetCode(item)
  if (!childCode) return
  const childCfg = await resolveChildConfig(childCode)
  if (!childCfg) return
  const columns = tableSheetColumnsFromConfig(childCfg)
  if (columns.length === 0) return
  const doc = handle.getDocument()
  const tableWidth = readTableSheetWidth(item)
  const prevColgroup = opts?.preserveColgroup
    ? readTableSheetColgroupFromDocument(doc, item.code)
    : null
  const table = buildTableSheetHeaderElement({
    columns: columns.map((c) => ({ code: c.code, caption: c.caption })),
    ...(prevColgroup && prevColgroup.length === columns.length
      ? { colgroup: prevColgroup }
      : tableWidth != null
        ? { contentWidth: tableWidth }
        : {}),
    tableExtension: {
      parentItemCode: item.code,
      childSheetCode: childCode,
    },
  })
  let next = replaceTableSheetInDocument(doc, item.code, table)
  next = patchTableSheetTitleNearTable(next, item.code, item.caption)
  handle.setDocument(withCeDesignerEditableTables(clonePlainCeDocument(next)))
  layoutRev.value += 1
  scheduleDocumentEmit()
}

function syncTableSheetTitleInDocument(parentItemCode: string, caption: string): void {
  if (!handle) return
  const next = patchTableSheetTitleNearTable(handle.getDocument(), parentItemCode, caption)
  handle.setDocument(clonePlainCeDocument(next))
  scheduleDocumentEmit()
}

/** 更新表前「【标题】」文案（插入时写入的那段） */
function patchTableSheetTitleNearTable(
  document: unknown,
  parentItemCode: string,
  caption: string,
): unknown {
  const src = document as { main?: unknown[] }
  const main = Array.isArray(src?.main) ? [...src.main] : []
  const want = parentItemCode.trim()
  const title = `【${(caption || want).trim() || want}】`
  const idx = main.findIndex((el) => {
    if (!el || typeof el !== 'object') return false
    const o = el as Record<string, unknown>
    if (String(o.type ?? '').toLowerCase() !== 'table') return false
    const ext = o.extension
    if (!ext || typeof ext !== 'object') return false
    return String((ext as { parentItemCode?: unknown }).parentItemCode ?? '').trim() === want
  })
  if (idx < 0) return document
  for (let i = idx - 1; i >= 0 && i >= idx - 3; i--) {
    const el = main[i]
    if (!el || typeof el !== 'object') continue
    const o = el as Record<string, unknown>
    const v = String(o.value ?? '')
    if (/^【.+】$/.test(v)) {
      main[i] = { ...o, value: title, bold: true }
      break
    }
  }
  return { ...src, main }
}

/** 设置选中控件最小宽度；传 null/0/空 表示内容自适应 */
function setMinWidth(px: number | null): boolean {
  return setLayoutProps({ minWidth: px })
}

/** 批量写入选中控件版式属性（不含 prefix/postfix） */
function setLayoutProps(partial: CeControlLayoutProps): boolean {
  if (!handle || !selected.value) return false
  const targetId = selected.value.id
  const conceptId = selected.value.conceptId ?? undefined
  const properties: Record<string, unknown> = {}

  if ('minWidth' in partial) {
    const px = partial.minWidth
    properties.minWidth =
      px == null || !Number.isFinite(px) || px <= 0 ? null : Math.round(px)
  }
  if ('underline' in partial) properties.underline = partial.underline ?? false
  if ('border' in partial) properties.border = partial.border ?? false
  if ('placeholder' in partial) {
    // 填写态提示写入 extension；配置态控件显示仍由 lock 维持「占位:标题」
    const fill = (partial.placeholder ?? '').trim() || '请输入'
    properties.extension = withFillPlaceholder(selected.value.extension, fill)
  }
  if ('preText' in partial) properties.preText = partial.preText ?? ''
  if ('postText' in partial) properties.postText = partial.postText ?? ''
  if ('flexDirection' in partial) {
    properties.flexDirection = partial.flexDirection === 'column' ? 'column' : 'row'
  }
  if ('dateFormat' in partial) properties.dateFormat = partial.dateFormat ?? ''
  if ('font' in partial) properties.font = partial.font ?? ''
  if ('size' in partial) {
    const s = partial.size
    properties.size = s == null || !Number.isFinite(s) || s <= 0 ? null : Math.round(s)
  }
  if ('bold' in partial) properties.bold = partial.bold ?? false
  if ('italic' in partial) properties.italic = partial.italic ?? false
  if ('highlight' in partial) properties.highlight = partial.highlight ?? ''

  if (Object.keys(properties).length === 0) return false
  handle.setControlProperties([
    {
      ...(targetId ? { id: targetId } : { conceptId }),
      properties,
    },
  ])
  const nextSel: CeControlSnapshot = { ...selected.value, ...partial }
  if ('placeholder' in partial && properties.extension) {
    nextSel.extension = properties.extension as Record<string, unknown>
    nextSel.placeholder = String(
      (properties.extension as Record<string, unknown>).fillPlaceholder ?? '请输入',
    )
  }
  selected.value = { ...nextSel, ...snapLayoutFromProps(properties) }
  scheduleDocumentEmit()
  return true
}

function snapLayoutFromProps(properties: Record<string, unknown>): CeControlLayoutProps {
  const out: CeControlLayoutProps = {}
  if ('minWidth' in properties) out.minWidth = (properties.minWidth as number | null) ?? null
  if ('underline' in properties) out.underline = Boolean(properties.underline)
  if ('border' in properties) out.border = Boolean(properties.border)
  if ('preText' in properties) out.preText = String(properties.preText ?? '')
  if ('postText' in properties) out.postText = String(properties.postText ?? '')
  if ('flexDirection' in properties) {
    out.flexDirection = properties.flexDirection === 'column' ? 'column' : 'row'
  }
  if ('dateFormat' in properties) out.dateFormat = String(properties.dateFormat ?? '')
  if ('font' in properties) out.font = String(properties.font ?? '')
  if ('size' in properties) out.size = (properties.size as number | null) ?? null
  if ('bold' in properties) out.bold = Boolean(properties.bold)
  if ('italic' in properties) out.italic = Boolean(properties.italic)
  if ('highlight' in properties) out.highlight = String(properties.highlight ?? '')
  return out
}

function focusControl(conceptId: string): void {
  const c = handle?.getControlByConceptId(conceptId)
  if (!c) return
  selected.value = c
  highlightedCode.value = conceptId
  const id = c.id?.trim()
  if (id) editorInst.value?.command.executeLocationControl?.(id)
  emit('controlSelect', { conceptId: c.conceptId ?? null, control: c })
}

function getApi(): DesignerApi {
  return {
    insertItem,
    bindItem,
    unbind,
    setMinWidth,
    setLayoutProps,
    getDocument: () => handle?.getDocument() ?? props.document,
    setDocument: (data) => {
      handle?.setDocument(data)
      lockPlaceholderControls()
      scheduleDocumentEmit()
    },
    getSelected: () => selected.value,
    getAlignment: () => alignment.value,
    focusControl,
  }
}

function boot(): void {
  destroy()
  if (!editorHost.value) return
  // 脱 Vue Proxy；解锁表格工具以便拖拽列宽（填写态再 withCeFormLockedTables）
  const data = withCeDesignerEditableTables(
    clonePlainCeDocument(props.document ?? []),
  ) as never
  // 配置态保留 CE 默认 {}；必填星走 prefix + 红 bracketColor；纸张沿用 CE 默认 A4
  const hostControl =
    (props.editorOptions?.control as Record<string, unknown> | undefined) ?? null
  const editorOpts: Record<string, unknown> = {
    ...(props.pageGap != null ? { pageGap: props.pageGap } : {}),
    ...(clonePlainCeDocument(props.editorOptions ?? {}) as Record<string, unknown>),
    control: {
      ...(hostControl ?? {}),
      bracketColor: CE_REQUIRED_BRACKET_COLOR,
    },
  }
  const inst = new Editor(editorHost.value, data, editorOpts) as unknown as CanvasEditorInstance
  editorInst.value = inst
  // TableSheet：可拖列宽；CE 无细粒度开关，拦截插/删行列命令
  installTableSheetStructureGuard(inst)
  handle = createCanvasEditorHandle(inst)

  unsubFocus = handle.onControlFocus((p) => {
    const hasControl = !!(p.control || p.conceptId)
    if (hasControl) {
      selectedTableCode.value = null
      selected.value = p.control ?? (p.conceptId ? { conceptId: p.conceptId, id: p.id } : null)
      const cid = selected.value?.conceptId?.trim() || null
      if (cid) highlightedCode.value = cid
      emit('controlSelect', {
        conceptId: cid,
        control: selected.value,
      })
    }
  })
  unsubRange =
    handle.onRangeElementClick?.((p) => {
      if (p.isTable && p.tableExtension) {
        const parentCode = String(p.tableExtension.parentItemCode ?? '').trim()
        if (parentCode && itemByCode.value.has(parentCode)) {
          selectTableSheet(parentCode)
          return
        }
      }
      // 点到非 TableSheet：清掉表格选中（控件选中由 onControlFocus 承接）
      if (selectedTableCode.value) {
        selectedTableCode.value = null
        if (!selected.value) {
          highlightedCode.value = null
          emit('controlSelect', { conceptId: null, control: null })
        }
      }
    }) ?? null
  unsubDoc =
    handle.onDocumentChange?.(() => {
      // 勿在每次 contentChange 上 lockPlaceholder：会 setControlProperties 打掉正文光标闪烁
      // 删除控件等版式变更只刷新 alignment / v-model
      if (lockingPlaceholders) return
      refreshAlignmentSoon()
    }) ?? null

  lockPlaceholderControls()
  layoutRev.value += 1
  handle.setEditorMode('edit')
  ready.value = true
  emit('ready', getApi())
  emit('alignment', alignment.value)
}

watch(
  editorHost,
  (el) => {
    if (el) boot()
  },
  { immediate: true },
)

watch(
  () => props.document,
  (doc) => {
    if (!ready.value || !handle) return
    if (syncingFromEditor) return
    // 外部重置文档时灌入（避免自身 emit 回环）
    try {
      const next = JSON.stringify(doc ?? [])
      if (lastEmittedDocJson && next === lastEmittedDocJson) return
      const cur = JSON.stringify(handle.getDocument())
      if (cur === next) {
        lastEmittedDocJson = next
        return
      }
      handle.setDocument(clonePlainCeDocument(doc ?? []))
      lockPlaceholderControls()
      lastEmittedDocJson = next
      layoutRev.value += 1
    } catch (e) {
      console.warn('[CeSheetDesigner] document sync failed; raw setDocument', e)
      handle.setDocument(doc ?? [])
      lockPlaceholderControls()
      layoutRev.value += 1
    }
  },
)

/** 字段 Required 变更时同步版式上的必填星（配置态） */
watch(
  () =>
    sheetItems.value
      .map((it) => `${it.code}:${toFlag(it.extProperties?.Required)}`)
      .join('|'),
  () => {
    if (!ready.value || !handle) return
    lockPlaceholderControls()
  },
)

onBeforeUnmount(() => destroy())

defineExpose({
  get ready() {
    return ready.value
  },
  get selected() {
    return selected.value
  },
  get boundItem() {
    return boundItem.value
  },
  get highlightedCode() {
    return highlightedCode.value
  },
  ...getApi(),
  reload: () => boot(),
})
</script>

<template>
  <!-- 设计器占满宿主给定盒子；编辑区仍透明，桌面底由宿主负责 -->
  <div class="sheet-ce-shell sheet-ce-shell--fill">
    <div v-if="$slots.toolbar" class="sheet-ce-shell__toolbar">
      <slot
        name="toolbar"
        :ready="ready"
        :api="getApi()"
        :selected="selected"
        :bound-item="boundItem"
        :config="config"
        :items="sheetItems"
      />
    </div>
    <CeDesignerFormatBar
      v-if="showFormatBar"
      :editor="editorInst"
      :disabled="!ready"
      :show-zone-switch="showZoneSwitch"
      :request-zone="showZoneSwitch ? requestZone : undefined"
    />
    <div class="sheet-ce-shell__body">
      <div
        v-if="sideWidth > 0"
        class="sheet-ce-shell__side sheet-ce-shell__side--rail"
        :style="{ width: sideWidth + 'px' }"
      >
        <NScrollbar class="sheet-ce-shell__side-scroll">
          <slot name="item-rail" v-bind="railCtx">
            <CeDesignerItemRail
              :items="sheetItems"
              :config="config"
              :highlighted-code="highlightedCode"
              :alignment="alignment"
              :insert-item="insertItem"
              :child-sheet-source="childSheetSource"
            />
          </slot>
        </NScrollbar>
      </div>
      <div class="sheet-ce-shell__editor">
        <NScrollbar class="sheet-ce-shell__scroll" x-scrollable>
          <div class="sheet-ce-shell__paper">
            <div ref="editorHost" class="sheet-ce-shell__editor-host" />
          </div>
        </NScrollbar>
      </div>
      <div
        v-if="sideWidth > 0"
        class="sheet-ce-shell__side"
        :style="{ width: sideWidth + 'px' }"
      >
        <NScrollbar class="sheet-ce-shell__side-scroll">
          <slot name="item-panel" v-bind="panelCtx">
            <CeDesignerItemPanel
              :concept-id="panelCtx.conceptId"
              :control="panelCtx.control"
              :bound-item="panelCtx.boundItem"
              :config="config"
              :items="sheetItems"
              :alignment="alignment"
              :child-sheet-source="childSheetSource"
              :is-table-sheet="panelCtx.isTableSheet"
              :bind-item="bindItem"
              :unbind="unbind"
              :set-layout-props="setLayoutProps"
              :patch-item="patchItem"
            />
          </slot>
        </NScrollbar>
      </div>
    </div>
    <!--
      sideWidth=0：无左右栏。
      - 有 #item-panel：仍经 overlay 渲染（避免 sideWidth=0 + 传了 panel 却空白）
      - 无 #item-panel：暴露 overlay 槽，宿主可自排默认 panelCtx
    -->
    <slot v-if="sideWidth <= 0" name="overlay" v-bind="panelCtx">
      <slot v-if="$slots['item-panel']" name="item-panel" v-bind="panelCtx" />
    </slot>
  </div>
</template>
