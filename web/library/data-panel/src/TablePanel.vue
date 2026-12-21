<script setup lang="ts">
import { h, inject, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { NDataTable } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import { DATA_PANEL_HOST_KEY, type DataPanelHost } from './host'
import {
  evalTableParse,
  flexWidths,
  type DataPanelTableColumn,
} from './evalParse'
import { mergePanelVars, resolveDataArgs } from './resolveArgs'
import {
  boxStyleToCss,
  resolveCellStyle,
  resolveRowStyle,
  type DataPanelTableStyle,
} from './tableStyle'
import type { DataPanelConfig } from './types'

const props = defineProps<{
  config?: DataPanelConfig | null
  vars?: Record<string, string> | null
  toolbarParams?: Record<string, string> | null
  /** 变化时静默重拉（实时刷新） */
  reloadToken?: number | string | null
}>()

const host = inject<DataPanelHost | null>(DATA_PANEL_HOST_KEY, null)

const wrapRef = ref<HTMLElement | null>(null)
/** Naive flex-height 要明确 px；用容器实测高度 → 表头固定 + 库内滚动条 */
const tablePxHeight = ref(0)
const loading = ref(false)
const error = ref('')
const columns = ref<DataTableColumns<Record<string, unknown>>>([])
const rows = ref<Record<string, unknown>[]>([])
const cellCss = ref<Record<string, Record<string, string>>>({})
let loadSeq = 0
let ro: ResizeObserver | null = null

function measureHeight() {
  const h = wrapRef.value?.clientHeight ?? 0
  if (h > 0 && h !== tablePxHeight.value) tablePxHeight.value = h
}

async function buildColumns(
  modelCols: DataPanelTableColumn[],
  style: DataPanelTableStyle | undefined,
  data: Record<string, unknown>[],
) {
  const headerCss = boxStyleToCss(style?.header)
  const cssMap: Record<string, Record<string, string>> = {}
  const widths = flexWidths(modelCols)
  const hasRules = !!style?.rowRules?.length || !!style?.cellRules?.length

  if (hasRules) {
    for (let i = 0; i < data.length; i++) {
      const row = data[i]!
      const rowSt = await resolveRowStyle(style, row)
      for (const c of modelCols) {
        const cellSt = await resolveCellStyle(style, c.key, row, rowSt)
        const css = boxStyleToCss(cellSt)
        if (css) cssMap[`${i}:${c.key}`] = css
      }
    }
  } else if (style?.columns) {
    // 无 when 规则时列样式与行内容无关：按列算一次，避免逐格异步求值
    const colCss: Record<string, Record<string, string>> = {}
    for (const c of modelCols) {
      const css = boxStyleToCss(style.columns[c.key])
      if (css) colCss[c.key] = css
    }
    for (let i = 0; i < data.length; i++) {
      for (const c of modelCols) {
        const css = colCss[c.key]
        if (css) cssMap[`${i}:${c.key}`] = css
      }
    }
  }
  cellCss.value = cssMap

  columns.value = modelCols.map((c, idx) => ({
    title: headerCss ? () => h('span', { style: headerCss }, c.title) : c.title,
    key: c.key,
    align: c.align ?? style?.columns?.[c.key]?.align,
    width: widths[idx],
    ellipsis: { tooltip: true },
    cellProps: (_row: Record<string, unknown>, rowIndex: number) => {
      const styleObj = cellCss.value[`${rowIndex}:${c.key}`]
      return styleObj ? { style: styleObj } : {}
    },
  }))
}

async function load() {
  const cfg = props.config
  if (!cfg?.dataSource?.trim() || !cfg.parse?.trim()) {
    error.value = '未配置 dataSource / parse'
    columns.value = []
    rows.value = []
    cellCss.value = {}
    return
  }
  if (!host?.callProcedure) {
    error.value = '未注入 DataPanelHost.callProcedure'
    columns.value = []
    rows.value = []
    cellCss.value = {}
    return
  }
  const seq = ++loadSeq
  const showSpinner = rows.value.length === 0 && columns.value.length === 0
  if (showSpinner) loading.value = true
  error.value = ''
  try {
    const merged = mergePanelVars(props.vars, props.toolbarParams)
    const args = resolveDataArgs(cfg.dataArgs, merged)
    const rawRows = await host.callProcedure(cfg.dataSource.trim(), args)
    if (seq !== loadSeq) return
    const model = await evalTableParse(cfg.parse, { rows: rawRows, args })
    if (seq !== loadSeq) return
    rows.value = model.rows
    await buildColumns(model.columns, cfg.style, model.rows)
  } catch (e) {
    if (seq !== loadSeq) return
    error.value = e instanceof Error ? e.message : '加载失败'
    columns.value = []
    rows.value = []
    cellCss.value = {}
  } finally {
    if (seq === loadSeq) loading.value = false
    void nextTick(() => measureHeight())
  }
}

watch(
  () =>
    props.config
      ? [
          props.config.dataSource,
          props.config.dataArgs,
          props.config.parse,
          JSON.stringify(props.config.style ?? null),
          JSON.stringify(props.vars ?? {}),
          JSON.stringify(props.toolbarParams ?? {}),
          props.reloadToken ?? 0,
        ]
      : null,
  () => void load(),
  { immediate: true },
)

onMounted(() => {
  void nextTick(() => measureHeight())
  if (typeof ResizeObserver === 'undefined') return
  ro = new ResizeObserver(() => measureHeight())
  if (wrapRef.value) ro.observe(wrapRef.value)
})

onBeforeUnmount(() => {
  ro?.disconnect()
  ro = null
})
</script>

<template>
  <div ref="wrapRef" class="dp-table-wrap">
    <div v-if="error" class="dp-hint dp-err">{{ error }}</div>
    <NDataTable
      v-else-if="tablePxHeight > 0"
      :columns="columns"
      :data="rows"
      :loading="loading"
      size="small"
      flex-height
      :style="{ height: `${tablePxHeight}px` }"
      :bordered="false"
      :single-line="true"
      :pagination="false"
      class="dp-tbl"
    />
  </div>
</template>

<style scoped>
.dp-table-wrap {
  width: 100%;
  height: 100%;
  min-height: 120px;
  min-width: 0;
  box-sizing: border-box;
  overflow: hidden;
}
.dp-tbl {
  width: 100%;
}
.dp-hint {
  padding: 12px;
  font-size: 13px;
  color: var(--n-text-color-3, #94a3b8);
}
.dp-err {
  color: var(--n-error-color, #e03131);
}
</style>
