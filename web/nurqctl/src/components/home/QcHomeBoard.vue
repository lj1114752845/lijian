<script setup lang="ts">
import { computed, nextTick, provide, reactive, ref, toRef, watch } from 'vue'
import { NButton } from 'naive-ui'
import { GridLayout, GridItem } from 'grid-layout-plus'
import {
  ChartPanel,
  DATA_PANEL_EDITING_KEY,
  DATA_PANEL_HOST_KEY,
  PanelToolbar,
  TablePanel,
} from '@lijian/data-panel'
import '@lijian/data-panel/style.css'
import type {
  QcHomeLayout,
  QcHomeWidget,
  QcHomeWidgetConfig,
  QcHomeWidgetType,
} from '../../types/qcHomeLayout'
import {
  cloneWidget,
  createQcHomeWidget,
  isPanelConfig,
  mergeToolbarParams,
  widgetTitle,
} from '../../types/qcHomeLayout'
import { qcDataPanelHost } from '../../dataPanel/host'
import WidgetConfigModal from './WidgetConfigModal.vue'

type GridPos = { i: string; x: number; y: number; w: number; h: number }

const props = defineProps<{
  layout: QcHomeLayout
  editing: boolean
  /** 实时刷新：递增后各面板重拉存过，不整板转圈 */
  dataEpoch?: number
}>()

const emit = defineEmits<{
  'update:layout': [QcHomeLayout]
}>()

/** 编辑缩放时关掉图表 autoresize，避免 ResizeObserver 打爆主线程 */
provide(DATA_PANEL_HOST_KEY, qcDataPanelHost)
provide(DATA_PANEL_EDITING_KEY, toRef(props, 'editing'))

/** 业务部件（含 type/title） */
const items = ref<QcHomeWidget[]>([])
/** 交给 grid-layout-plus 的几何数组（稳定引用，避免 computed 每次 new 数组触发死循环） */
const gridLayout = ref<GridPos[]>([])
/** 各面板 toolbar 运行时值（不落库；按 config.toolbar 默认初始化） */
const toolbarParams = reactive<Record<string, Record<string, string>>>({})

function syncToolbarParams(widgets: QcHomeWidget[]) {
  const keep = new Set(widgets.map((w) => w.i))
  for (const id of Object.keys(toolbarParams)) {
    if (!keep.has(id)) delete toolbarParams[id]
  }
  for (const w of widgets) {
    const tb = isPanelConfig(w.config) ? w.config.toolbar : undefined
    if (!tb?.length) {
      delete toolbarParams[w.i]
      continue
    }
    toolbarParams[w.i] = mergeToolbarParams(tb, toolbarParams[w.i])
  }
}

function setToolbarParams(id: string, next: Record<string, string>) {
  toolbarParams[id] = next
}

/** 固定行高：超出视口由外层 NScrollbar 滚动，不压缩面板 */
const ROW_HEIGHT = 24
const MARGIN_Y = 10

/** 正在从 props / 本地写回，忽略 grid 回抛 */
let syncing = false

function fingerprint(widgets: Array<{ i: string; x: number; y: number; w: number; h: number; type?: string }>) {
  return widgets
    .map((w) => `${w.i}:${Math.round(w.x)}:${Math.round(w.y)}:${Math.round(w.w)}:${Math.round(w.h)}:${w.type ?? ''}`)
    .sort()
    .join('|')
}

function contentKey(w: QcHomeWidget): string {
  return `${w.i}|${w.type}|${w.title ?? ''}|${JSON.stringify(w.config ?? {})}`
}

function toGrid(widgets: QcHomeWidget[]): GridPos[] {
  return widgets.map((w) => ({ i: w.i, x: w.x, y: w.y, w: w.w, h: w.h }))
}

function applyWidgets(next: QcHomeWidget[], emitUp: boolean) {
  const geoSame =
    fingerprint(next) === fingerprint(items.value) &&
    fingerprint(toGrid(next)) === fingerprint(gridLayout.value)
  const metaSame =
    next.map(contentKey).sort().join('#') === items.value.map(contentKey).sort().join('#')
  if (geoSame && metaSame) return
  syncing = true
  items.value = next.map((w) => cloneWidget(w))
  syncToolbarParams(items.value)
  if (!geoSame) {
    gridLayout.value = toGrid(items.value)
  }
  void nextTick(() => {
    syncing = false
  })
  if (emitUp) {
    emit('update:layout', { version: 1, widgets: items.value.map((w) => cloneWidget(w)) })
  }
}

const configShow = ref(false)
const configTargetId = ref<string | null>(null)
const configTarget = computed(() =>
  configTargetId.value ? items.value.find((w) => w.i === configTargetId.value) ?? null : null,
)

function openConfig(id: string) {
  if (!props.editing) return
  configTargetId.value = id
  configShow.value = true
}

function onConfigSave(patch: { title: string; config: QcHomeWidgetConfig }) {
  const id = configTargetId.value
  if (!id) return
  const next = items.value.map((w) =>
    w.i === id
      ? {
          ...cloneWidget(w),
          title: patch.title,
          config: Object.keys(patch.config).length ? { ...patch.config } : undefined,
        }
      : cloneWidget(w),
  )
  items.value = next
  syncToolbarParams(next)
  emit('update:layout', { version: 1, widgets: next })
}

watch(
  () => props.layout,
  (lay) => {
    applyWidgets(
      (lay.widgets || []).map((w) => ({ ...w })),
      false,
    )
  },
  { immediate: true, deep: true },
)

/**
 * grid-layout-plus：拖拽/缩放结束只发 layout-updated，不发 update:layout
 *（update:layout 仅响应式断点切换）。必须用 layout-updated 回写几何。
 */
function onLayoutUpdated(next: GridPos[]) {
  if (syncing) return
  const normalized = next.map((g) => ({
    i: String(g.i),
    x: Math.round(g.x),
    y: Math.round(g.y),
    w: Math.round(g.w),
    h: Math.round(g.h),
  }))
  if (fingerprint(normalized) !== fingerprint(gridLayout.value)) {
    gridLayout.value = normalized
  }
  if (!props.editing) return
  const byId = new Map(items.value.map((w) => [w.i, w]))
  const merged: QcHomeWidget[] = []
  for (const g of normalized) {
    const prev = byId.get(g.i)
    if (!prev) continue
    merged.push({ ...prev, ...g })
  }
  if (fingerprint(merged) === fingerprint(items.value)) return
  syncing = true
  items.value = merged
  void nextTick(() => {
    syncing = false
  })
  emit('update:layout', { version: 1, widgets: items.value.map((w) => ({ ...w })) })
}

function widgetOf(i: string): QcHomeWidget | undefined {
  return items.value.find((w) => w.i === i)
}

function toolbarOf(i: string) {
  const cfg = widgetOf(i)?.config
  return isPanelConfig(cfg) && cfg.toolbar?.length ? cfg.toolbar : null
}

function addWidget(type: QcHomeWidgetType) {
  if (!props.editing) return
  applyWidgets([...items.value, createQcHomeWidget(type, items.value)], true)
}

function removeWidget(id: string) {
  if (!props.editing) return
  applyWidgets(
    items.value.filter((w) => w.i !== id),
    true,
  )
}

/** 保存前取当前几何（含拖拽后尚未漏写到父级的情况） */
function snapshotLayout(): QcHomeLayout {
  const byId = new Map(items.value.map((w) => [w.i, w]))
  const widgets: QcHomeWidget[] = []
  for (const g of gridLayout.value) {
    const prev = byId.get(g.i)
    if (!prev) continue
    widgets.push({
      ...prev,
      x: Math.round(g.x),
      y: Math.round(g.y),
      w: Math.round(g.w),
      h: Math.round(g.h),
    })
  }
  // grid 未含的残留项（极少）仍保留
  for (const w of items.value) {
    if (!widgets.some((x) => x.i === w.i)) widgets.push({ ...w })
  }
  return { version: 1, widgets }
}

defineExpose({ addWidget, snapshotLayout })
</script>

<template>
  <div class="board-wrap">
    <div v-if="!items.length" class="board-empty">
      <template v-if="editing">暂无组件，请点顶栏「添加图表 / 添加表格」</template>
      <template v-else>暂无组件</template>
    </div>
    <!--
      边框/内边距必须在 GridLayout 外层：autoSize 写死 height 不含 padding，
      若写在同一节点上（即便 border-box）会把格子挤出十来像素，凭空出滚动条。
    -->
    <div v-else class="board-frame">
      <GridLayout
        :layout="gridLayout"
        :col-num="12"
        :row-height="ROW_HEIGHT"
        :margin="[10, MARGIN_Y]"
        :is-draggable="editing"
        :is-resizable="editing"
        :vertical-compact="true"
        :use-css-transforms="true"
        class="board-grid"
        @layout-updated="onLayoutUpdated"
      >
        <GridItem
          v-for="g in gridLayout"
          :key="g.i"
          :i="g.i"
          :x="g.x"
          :y="g.y"
          :w="g.w"
          :h="g.h"
          class="tile"
          :class="{ editing }"
        >
          <div class="tile-head">
            <span class="tile-title">{{ widgetTitle(widgetOf(String(g.i))!) }}</span>
            <PanelToolbar
              v-if="toolbarOf(String(g.i))"
              :controls="toolbarOf(String(g.i))!"
              :model-value="toolbarParams[String(g.i)] || {}"
              @update:model-value="(v) => setToolbarParams(String(g.i), v)"
            />
            <div v-if="editing" class="tile-actions">
              <span class="tile-drag">拖拽</span>
              <NButton size="tiny" quaternary @click.stop="openConfig(String(g.i))">配置</NButton>
              <NButton size="tiny" quaternary type="error" @click.stop="removeWidget(String(g.i))">
                移除
              </NButton>
            </div>
          </div>
          <div class="tile-body">
            <ChartPanel
              v-if="widgetOf(String(g.i))?.type === 'chart'"
              :config="widgetOf(String(g.i))?.config"
              :toolbar-params="toolbarParams[String(g.i)] || null"
              :reload-token="dataEpoch ?? 0"
            />
            <TablePanel
              v-else-if="widgetOf(String(g.i))?.type === 'table'"
              :config="widgetOf(String(g.i))?.config"
              :toolbar-params="toolbarParams[String(g.i)] || null"
              :reload-token="dataEpoch ?? 0"
            />
          </div>
        </GridItem>
      </GridLayout>
    </div>

    <WidgetConfigModal
      v-model:show="configShow"
      :widget="configTarget"
      @save="onConfigSave"
    />
  </div>
</template>

<style scoped>
.board-wrap {
  position: relative;
  width: 100%;
  max-width: 100%;
  box-sizing: border-box;
}

.board-empty {
  min-height: 240px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text-muted);
  background: linear-gradient(180deg, var(--color-surface) 0%, var(--mix-color-page-72-color-surface) 100%);
  border: 1px dashed var(--color-border);
  border-radius: 12px;
  box-sizing: border-box;
}

.board-frame {
  width: 100%;
  max-width: 100%;
  background: linear-gradient(180deg, var(--color-surface) 0%, var(--mix-color-page-72-color-surface) 100%);
  border: 1px solid var(--color-border);
  border-radius: 12px;
  padding: 4px;
  box-sizing: border-box;
  overflow: hidden;
}

.board-grid {
  width: 100%;
}

.tile {
  /* 必须撑满 vue-grid-item，否则 chart height:100% 得到 0 → ECharts 报 DOM 宽高为 0 */
  box-sizing: border-box;
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--color-surface);
  border: 1px solid var(--mix-color-primary-12-color-border);
  border-radius: 10px;
  box-shadow: 0 4px 12px var(--card-shadow);
  overflow: hidden;
}

.tile.editing {
  outline: 1px dashed rgba(var(--color-primary-rgb), 0.45);
}

.tile-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 10px 4px;
  flex: 0 0 auto;
}

.tile-title {
  font-size: 13px;
  font-weight: 700;
  color: var(--color-text);
  flex: 0 0 auto;
  max-width: 40%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tile-actions {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}

.tile-drag {
  font-size: 12px;
  color: var(--color-text-muted);
  font-weight: 600;
}

.tile-body {
  flex: 1 1 auto;
  min-height: 0;
  height: 0; /* 与 flex:1 配合：占满标题栏以下剩余高度 */
  padding: 0 8px 8px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
}

.tile-body > * {
  flex: 1 1 auto;
  min-height: 0;
  min-width: 0;
}
</style>
