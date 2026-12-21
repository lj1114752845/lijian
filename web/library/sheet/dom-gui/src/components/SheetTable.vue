<script setup lang="ts">
import {
  computed,
  nextTick,
  onBeforeUnmount,
  reactive,
  ref,
  shallowRef,
  watch,
} from 'vue'
import { NMessageProvider, NScrollbar, NSpin } from 'naive-ui'
import type { MessageProviderProps } from 'naive-ui'

import {
  SheetEngine,
  beginScriptCacheSession,
  endScriptCacheSession,
  isFlagOn,
  toFlag,
} from '@sheet/core'
import type {
  ApiExecutor,
  ConfirmHandler,
  CrossSheetData,
  RecordData,
  ServerSqlExecutor,
  SheetConfigData,
  SheetInteractionMode,
  SheetItemData,
} from '@sheet/core'

import { createAsyncMutex } from '../composables/useAsyncMutex'
import type { FieldViewModel, GlobalMessage } from '../composables/fieldTypes'
import { sheetThemeStyle } from '../theme'
import type { SheetTableTheme } from '../theme'
import TableCell from './table/TableCell.vue'
import TableMessageBridge from './table/TableMessageBridge.vue'

defineOptions({ inheritAttrs: false })

/**
 * SheetTable：按 config 拉齐列，每行一个 SheetEngine。
 * 宿主传入 config / host / $Param；用 init/addRows 装载行。
 * 对外通过 exportRows() 取 RecordData[]。
 */

export interface SheetTableHost {
  confirm?: ConfirmHandler
  api?: ApiExecutor
  serverSql?: ServerSqlExecutor
  crossSheetData?: CrossSheetData
}

interface TableRow {
  key: string
  engine: SheetEngine
  fields: Record<string, FieldViewModel>
  fieldOrder: string[]
  score: number | null
  /** 与 record.status 对齐，供宿主归档判断 / exportJSON */
  status: 0 | 1 | 2
  unsubscribe: (() => void) | null
}

type HeaderNode =
  | { kind: 'leaf'; key: string; item: SheetItemData }
  | { kind: 'group'; key: string; name: string; items: SheetItemData[] }

/** 不作为表格列展示的控件类型 */
const SKIP_COLUMN_TYPES = new Set(['DataSource', 'Hidden', 'TableSheet'])

const props = defineProps<{
  config: SheetConfigData
  /** 初始行；变更由内部维护并 rowsChange 回传 */
  rows?: RecordData[] | null
  operator?: { code?: string | null; name?: string | null }
  patientId?: string | null
  visitId?: string | null
  externalParams?: Record<string, unknown>
  host?: SheetTableHost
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
  rowsChange: [rows: RecordData[]]
}>()

const themeStyle = computed(() => sheetThemeStyle(props.theme))
const mutex = createAsyncMutex()

const loading = ref(false)
const ready = ref(false)
const tableRows = shallowRef<TableRow[]>([])
const tableScrollRef = ref<{ scrollTo: (opts: { top?: number; left?: number }) => void } | null>(
  null,
)
const messages = reactive<GlobalMessage[]>([])

let keySeq = 0
let loadGen = 0
/** 内部 emit rowsChange 时跳过对 props.rows 的回写监听 */
let suppressRowsWatch = false

const columnItems = computed(() =>
  [...(props.config.items ?? [])]
    .filter(
      (it) =>
        !(
          SKIP_COLUMN_TYPES.has(it.controlType) ||
          isFlagOn(toFlag(it.extProperties?.Hide))
        ),
    )
    .sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0)),
)

const headerNodes = computed((): HeaderNode[] => {
  const items = columnItems.value
  const nodes: HeaderNode[] = []
  let i = 0
  while (i < items.length) {
    const cur = items[i]!
    const g = (cur.groupName ?? '').trim()
    if (!g) {
      nodes.push({ kind: 'leaf', key: cur.code, item: cur })
      i += 1
      continue
    }
    const group: SheetItemData[] = [cur]
    let j = i + 1
    while (j < items.length && (items[j]!.groupName ?? '').trim() === g) {
      group.push(items[j]!)
      j += 1
    }
    nodes.push({
      kind: 'group',
      key: `g:${g}:${cur.code}`,
      name: g,
      items: group,
    })
    i = j
  }
  return nodes
})

const hasGroups = computed(() => headerNodes.value.some((n) => n.kind === 'group'))

const tableLockedMode = computed(() => (props.interactionMode ?? 'edit') !== 'edit')

function isRowLocked(row: TableRow): boolean {
  return tableLockedMode.value || row.status === 2
}

function nextRowKey(): string {
  keySeq += 1
  return `r-${keySeq}-${Date.now().toString(36)}`
}

function makeRow(engine: SheetEngine): TableRow {
  return {
    key: nextRowKey(),
    engine,
    fields: reactive({}),
    fieldOrder: [],
    score: null,
    status: 0,
    unsubscribe: null,
  }
}

function fieldViewOf(engine: SheetEngine, code: string): FieldViewModel {
  const item = engine.getItem(code)!
  const snap = engine.getFieldState(code)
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

function refreshRow(row: TableRow): void {
  const order = row.engine.getItems().map((i) => i.code)
  const next: Record<string, FieldViewModel> = {}
  for (const code of order) {
    next[code] = fieldViewOf(row.engine, code)
  }
  for (const code of Object.keys(row.fields)) {
    if (!(code in next)) delete row.fields[code]
  }
  Object.assign(row.fields, next)
  row.fieldOrder = order
  const rec = row.engine.exportJSON().record
  row.score = rec.score ?? null
  row.status = (rec.status ?? 0) as 0 | 1 | 2
}

function subscribeRow(row: TableRow): void {
  row.unsubscribe?.()
  row.unsubscribe = row.engine.subscribe({
    onFieldChange: (code, value, text, additionalText) => {
      const vm = row.fields[code]
      if (!vm) return
      vm.data.value = value
      vm.data.text = text
      vm.data.additionalText = additionalText
      vm.errors = row.engine.getFieldErrors(code)
    },
    onVisibilityChange: (code, visible) => {
      const vm = row.fields[code]
      if (vm) vm.ui.visible = visible
    },
    onRequiredChange: (code, required) => {
      const vm = row.fields[code]
      if (vm) vm.ui.required = required
    },
    onReadonlyChange: (code) => {
      const vm = row.fields[code]
      if (!vm) return
      const snap = row.engine.getFieldState(code)
      vm.ui.isReadonly = snap.ui.isReadonly
      vm.ui.disabled = snap.ui.disabled
    },
    onStyleChange: (code, style) => {
      const vm = row.fields[code]
      if (vm) vm.ui.style = style
    },
    onOptionsChange: (code, options) => {
      const vm = row.fields[code]
      if (vm) vm.options = options
    },
    onValidationChange: (code, _ok, errors) => {
      const vm = row.fields[code]
      if (vm) vm.errors = errors
    },
    onMessage: (type, message) => {
      messages.push({ type, message, ts: Date.now() })
    },
    onScoreChange: (score) => {
      row.score = score
    },
    onRecordChange: () => {
      refreshRow(row)
      emitRowsChange()
    },
  })
}

function disposeRow(row: TableRow): void {
  row.unsubscribe?.()
  row.unsubscribe = null
}

function emitRowsChange(): void {
  if (!ready.value) return
  suppressRowsWatch = true
  emit('rowsChange', exportRows())
  queueMicrotask(() => {
    queueMicrotask(() => {
      suppressRowsWatch = false
    })
  })
}

function createEngine(): SheetEngine {
  return new SheetEngine({
    confirm: props.host?.confirm,
    api: props.host?.api,
    serverSql: props.host?.serverSql,
    crossSheetData: props.host?.crossSheetData,
    operator: props.operator,
    interactionMode: props.interactionMode ?? 'edit',
  })
}

async function bootEngine(engine: SheetEngine, record: RecordData | null | undefined): Promise<void> {
  if (props.operator) {
    engine.setOperator(props.operator.code, props.operator.name)
  }
  engine.setInteractionMode(props.interactionMode ?? 'edit')
  engine.loadConfig(props.config)
  if (props.externalParams) {
    await engine.setExternalParams(props.externalParams)
  }
  if (record) {
    await engine.importJSON(record)
  } else {
    await engine.createData(props.config.code, props.patientId, props.visitId)
  }
}

async function withScriptCache<T>(fn: () => Promise<T>): Promise<T> {
  const token = beginScriptCacheSession()
  try {
    return await fn()
  } finally {
    endScriptCacheSession(token)
  }
}

async function rebuildTable(sourceRows: RecordData[] | null | undefined): Promise<void> {
  const gen = ++loadGen
  loading.value = true
  ready.value = false
  const built: TableRow[] = []
  try {
    for (const row of tableRows.value) disposeRow(row)
    tableRows.value = []

    const list = sourceRows ?? []
    await withScriptCache(async () => {
      for (const rec of list) {
        if (gen !== loadGen) return
        await mutex.run(async () => {
          if (gen !== loadGen) return
          const engine = createEngine()
          await bootEngine(engine, rec)
          const row = makeRow(engine)
          subscribeRow(row)
          refreshRow(row)
          built.push(row)
        })
      }
    })

    if (gen !== loadGen) {
      for (const row of built) disposeRow(row)
      return
    }

    tableRows.value = built
    ready.value = true
    emit('ready', {
      registerParams,
      clearExternalParams,
    })
    emitRowsChange()
  } catch (err) {
    for (const row of built) disposeRow(row)
    if (gen === loadGen) {
      tableRows.value = []
      const msg = err instanceof Error ? err.message : String(err)
      messages.push({ type: 'error', message: msg, ts: Date.now() })
    }
  } finally {
    if (gen === loadGen) loading.value = false
  }
}

async function addRows(records: Array<RecordData | null | undefined>): Promise<RecordData[]> {
  // 10-H2：归档/只读态禁止加行（运行时 interactionMode 切换即生效）
  if (tableLockedMode.value) return []
  const out: RecordData[] = []
  const built: TableRow[] = []
  loading.value = true
  try {
    await withScriptCache(async () => {
      for (const rec of records) {
        await mutex.run(async () => {
          const engine = createEngine()
          await bootEngine(engine, rec ?? null)
          const row = makeRow(engine)
          subscribeRow(row)
          refreshRow(row)
          built.push(row)
          out.push(engine.exportJSON())
        })
      }
    })
    // 新行插到顶部（护理记录：最新在上）
    tableRows.value = [...built, ...tableRows.value]
    emitRowsChange()
    await nextTick()
    tableScrollRef.value?.scrollTo({ top: 0, left: 0 })
    return out
  } finally {
    loading.value = false
  }
}

async function addRow(record?: RecordData | null): Promise<RecordData> {
  const [one] = await addRows([record ?? null])
  return one!
}

function removeRow(rowKeyOrIndex: string | number): void {
  // 10-H2：归档/只读态禁止删行；已保存（归档）行 likewise 不可删
  if (tableLockedMode.value) return
  const list = tableRows.value
  const idx =
    typeof rowKeyOrIndex === 'number'
      ? rowKeyOrIndex
      : list.findIndex((r) => r.key === rowKeyOrIndex)
  if (idx < 0 || idx >= list.length) return
  if (isRowLocked(list[idx]!)) return
  disposeRow(list[idx]!)
  tableRows.value = list.filter((_, i) => i !== idx)
  emitRowsChange()
}

function exportRows(options?: { changedOnly?: boolean }): RecordData[] {
  return tableRows.value.map((r) => r.engine.exportJSON(options))
}

async function registerParams(params: Record<string, unknown>): Promise<void> {
  if (!ready.value) {
    console.warn('[SheetTable] registerParams ignored: table not ready')
    return
  }
  for (const row of tableRows.value) {
    await mutex.run(() => row.engine.setExternalParams(params))
  }
}

async function clearExternalParams(): Promise<void> {
  if (!ready.value) {
    console.warn('[SheetTable] clearExternalParams ignored: table not ready')
    return
  }
  for (const row of tableRows.value) {
    await mutex.run(() => row.engine.clearExternalParams())
  }
}

async function validateAll(): Promise<boolean> {
  let ok = true
  for (const row of tableRows.value) {
    // core 返回 { valid, errors }；本 API 对宿主只暴露 boolean（如 BedSheetRecordView）
    const result = await mutex.run(() => row.engine.validateAll())
    if (!result.valid) ok = false
    refreshRow(row)
  }
  return ok
}

async function setCellValue(
  row: TableRow,
  code: string,
  value: string | null,
  text?: string | null,
  additionalText?: string | null,
): Promise<void> {
  if (isRowLocked(row)) return
  await mutex.run(() => row.engine.setFieldValue(code, value, text, additionalText))
  refreshRow(row)
  emitRowsChange()
}

function dismissMessage(ts: number): void {
  const i = messages.findIndex((m) => m.ts === ts)
  if (i >= 0) messages.splice(i, 1)
}

function rowRecord(row: TableRow): RecordData {
  return row.engine.exportJSON()
}

function rowStatus(row: TableRow): 0 | 1 | 2 {
  return row.status
}

watch(
  () => props.interactionMode,
  (mode) => {
    const m = mode ?? 'edit'
    for (const row of tableRows.value) {
      row.engine.setInteractionMode(m)
      refreshRow(row)
    }
  },
)

watch(
  () => props.config,
  () => {
    void rebuildTable(props.rows)
  },
)

watch(
  () => props.rows,
  (rows) => {
    if (suppressRowsWatch) return
    void rebuildTable(rows)
  },
  { immediate: true },
)

watch(
  () => props.host,
  (host) => {
    for (const row of tableRows.value) {
      row.engine.setHost({
        confirm: host?.confirm,
        api: host?.api,
        serverSql: host?.serverSql,
        crossSheetData: host?.crossSheetData,
      })
    }
  },
)

watch(
  () => props.operator,
  (op) => {
    for (const row of tableRows.value) {
      row.engine.setOperator(op?.code, op?.name)
    }
  },
)

watch(
  () => props.externalParams,
  (params) => {
    if (ready.value && params) void registerParams(params)
  },
  { deep: true },
)

/** Tab 焦点进入表格后，让 NScrollbar 跟随滚动到所在单元格；否则焦点会跑到可视区外 */
function handleFocusIn(event: FocusEvent): void {
  const target = event.target
  if (!(target instanceof HTMLElement)) return
  const cell = target.closest('td')
  if (!(cell instanceof HTMLElement)) return
  // 操作列 sticky 在右侧，始终可见，无需跟随滚动
  if (cell.classList.contains('col-append')) return
  const table = cell.closest('table')
  const container = cell.closest('.n-scrollbar-container')
  if (container instanceof HTMLElement && table instanceof HTMLElement) {
    // 粘性表头/操作列会盖住滚动口；留出对应内边距，scrollIntoView 才不会停在被遮住的位置
    const head = table.querySelector('thead')
    container.style.scrollPaddingTop =
      head instanceof HTMLElement ? `${head.getBoundingClientRect().height}px` : '0px'
    const sticky = table.querySelector('thead th.col-append')
    container.style.scrollPaddingRight =
      sticky instanceof HTMLElement ? `${sticky.getBoundingClientRect().width}px` : '0px'
  }
  cell.scrollIntoView({ block: 'nearest', inline: 'nearest' })
}

onBeforeUnmount(() => {
  loadGen += 1
  for (const row of tableRows.value) disposeRow(row)
  // 勿盲调 endScriptCacheSession()：多表并存时会踢掉其它表的 withScriptCache 窗口；
  // 会话由 withScriptCache 的 begin/end(token) 配对关闭。
})

defineExpose({
  addRow,
  addRows,
  removeRow,
  exportRows,
  validateAll,
  registerParams,
  clearExternalParams,
  tableRows,
})

const messageThemeOverrides: NonNullable<MessageProviderProps['themeOverrides']> = {
  colorSuccess: '#18a058',
  textColorSuccess: '#fff',
  iconColorSuccess: '#fff',
  closeIconColorSuccess: '#fff',
  closeIconColorHoverSuccess: '#fff',
  closeIconColorPressedSuccess: '#fff',
  closeColorHoverSuccess: 'rgba(255, 255, 255, 0.16)',
  closeColorPressedSuccess: 'rgba(255, 255, 255, 0.28)',
  colorError: '#d03050',
  textColorError: '#fff',
  iconColorError: '#fff',
  closeIconColorError: '#fff',
  closeIconColorHoverError: '#fff',
  closeIconColorPressedError: '#fff',
  closeColorHoverError: 'rgba(255, 255, 255, 0.16)',
  closeColorPressedError: 'rgba(255, 255, 255, 0.28)',
}

</script>

<template>
  <NMessageProvider placement="top" :theme-overrides="messageThemeOverrides">
    <div class="sheet-table" :style="themeStyle" @focusin="handleFocusIn">
      <TableMessageBridge :messages="messages" @dismiss="dismissMessage" />
      <NSpin :show="loading" class="spin">
        <NScrollbar
          ref="tableScrollRef"
          x-scrollable
          trigger="hover"
          class="table-scroll"
        >
          <table class="grid" :class="{ 'has-groups': hasGroups }">
            <thead>
              <template v-if="hasGroups">
                <tr>
                  <th class="col-idx" rowspan="2">#</th>
                  <template v-for="node in headerNodes" :key="node.key">
                    <th v-if="node.kind === 'leaf'" class="col-field" rowspan="2">
                      <span>{{ node.item.caption }}</span>
                      <span
                        v-if="isFlagOn(toFlag(node.item.extProperties?.Required))"
                        class="req"
                      >*</span>
                    </th>
                    <th
                      v-else
                      class="col-group"
                      :colspan="node.items.length"
                    >
                      {{ node.name }}
                    </th>
                  </template>
                  <th v-if="$slots.append" class="col-append" rowspan="2">
                    <slot name="append-header" />
                  </th>
                </tr>
                <tr>
                  <template v-for="node in headerNodes" :key="`sub-${node.key}`">
                    <template v-if="node.kind === 'group'">
                      <th
                        v-for="it in node.items"
                        :key="it.code"
                        class="col-field col-sub"
                      >
                        <span>{{ it.caption }}</span>
                        <span
                          v-if="isFlagOn(toFlag(it.extProperties?.Required))"
                          class="req"
                        >*</span>
                      </th>
                    </template>
                  </template>
                </tr>
              </template>
              <tr v-else>
                <th class="col-idx">#</th>
                <th
                  v-for="it in columnItems"
                  :key="it.code"
                  class="col-field"
                >
                  <span>{{ it.caption }}</span>
                  <span
                    v-if="isFlagOn(toFlag(it.extProperties?.Required))"
                    class="req"
                  >*</span>
                </th>
                <th v-if="$slots.append" class="col-append">
                  <slot name="append-header" />
                </th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(row, index) in tableRows" :key="row.key">
                <td class="col-idx">{{ index + 1 }}</td>
                <td
                  v-for="it in columnItems"
                  :key="`${row.key}:${it.code}`"
                  class="col-field"
                >
                  <TableCell
                    v-if="row.fields[it.code]"
                    :vm="row.fields[it.code]!"
                    :table-locked="isRowLocked(row)"
                    @update="(v, t, a) => setCellValue(row, it.code, v, t, a)"
                  />
                </td>
                <td v-if="$slots.append" class="col-append">
                  <slot
                    name="append"
                    :row-key="row.key"
                    :index="index"
                    :record="rowRecord(row)"
                    :status="rowStatus(row)"
                    :remove="() => removeRow(row.key)"
                  />
                </td>
              </tr>
              <tr v-if="!loading && tableRows.length === 0">
                <td
                  class="empty"
                  :colspan="columnItems.length + 1 + ($slots.append ? 1 : 0)"
                >
                  暂无数据
                </td>
              </tr>
            </tbody>
          </table>
        </NScrollbar>
      </NSpin>
    </div>
  </NMessageProvider>
</template>

<style scoped>
.sheet-table {
  --sheet-text: #1f2225;
  --sheet-text-secondary: #555;
  --sheet-text-muted: #888;
  --sheet-danger: #d03050;
  --sheet-surface: transparent;
  --sheet-card: #fff;
  --sheet-border: #e5e7eb;
  color: var(--sheet-text);
  background: var(--sheet-surface);
  width: 100%;
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.sheet-table :deep(.spin),
.sheet-table :deep(.n-spin-container),
.sheet-table :deep(.n-spin-content) {
  flex: 1;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
}

/* Naive NScrollbar：细轨悬浮条；表头 sticky 依赖其内部 container 滚动 */
.table-scroll {
  flex: 1;
  min-height: 0;
  height: 100%;
  max-height: 100%;
}

.sheet-table :deep(.table-scroll.n-scrollbar),
.sheet-table :deep(.table-scroll > .n-scrollbar-container) {
  height: 100%;
  max-height: 100%;
  min-height: 0;
}

.sheet-table :deep(.table-scroll .n-scrollbar-content) {
  min-height: 100%;
  box-sizing: border-box;
}

.grid {
  border-collapse: collapse;
  width: max-content;
  min-width: 100%;
  font-size: 13px;
}

.grid th,
.grid td {
  border: 1px solid var(--sheet-border);
  padding: 4px 6px;
  vertical-align: middle;
  background: var(--sheet-card);
}

.grid thead th {
  position: sticky;
  top: 0;
  z-index: 2;
  /* Chrome 108：无 color-mix；略深于 --sheet-card 的表头底 */
  background: var(--sheet-thead-bg, var(--sheet-border, #eef2f6));
  font-weight: 600;
  white-space: nowrap;
  color: var(--sheet-text-secondary);
}

.col-idx {
  width: 36px;
  text-align: center;
  color: var(--sheet-text-muted);
}

.col-field {
  min-width: 96px;
}

.col-group {
  text-align: center;
  font-weight: 600;
}

.col-sub {
  font-weight: 500;
}

.col-append {
  position: sticky;
  right: 0;
  z-index: 3;
  white-space: nowrap;
  min-width: 88px;
  background: var(--sheet-card);
  box-shadow: -8px 0 8px -8px rgba(0, 0, 0, 0.35);
}

.grid thead th.col-append {
  z-index: 4;
}

.req {
  color: var(--sheet-danger);
  margin-left: 2px;
}

.empty {
  text-align: center;
  color: var(--sheet-text-muted);
  padding: 24px 8px;
}
</style>
