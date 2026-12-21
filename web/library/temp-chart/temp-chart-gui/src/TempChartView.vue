<script setup lang="ts">
/**
 * 体温单画布组件：structure 驱动绘制。
 * - zoom：Konva stage.scale（非 CSS）
 * - selectedKey：有值则高亮对应积木；传 null 则无高亮（由宿主控布局/预览）
 * 纸面色固定临床默认；宿主页面皮肤由护理 DOM（--color-*）自行跟随。
 */
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import {
  paintTemperatureChart,
  updateStructureSelection,
  type ITemperatureChartData,
  type TemperatureChartOrientation,
  type PaintTemperatureChartResult,
  type LayoutStructureNode,
  type Box,
} from '@lijian/temp-chart-core'

const props = withDefaults(
  defineProps<{
    data: ITemperatureChartData
    orientation?: TemperatureChartOrientation
    selectedKey?: string | null
    structure?: LayoutStructureNode | null
    /** 视图缩放，1=100%；Konva 实现 */
    zoom?: number
  }>(),
  {
    orientation: 'landscape',
    selectedKey: null,
    structure: null,
    zoom: 1,
  },
)

const hostRef = ref<HTMLDivElement | null>(null)
let stage: PaintTemperatureChartResult['stage'] | null = null
let nodeBoxes: Map<string, Box> | null = null
let logicalW = 0
let logicalH = 0

function dpr(): number {
  if (typeof window === 'undefined') return 2
  return Math.min(3, Math.max(2, window.devicePixelRatio || 2))
}

function zoomValue(): number {
  const z = props.zoom
  return Number.isFinite(z) && (z as number) > 0 ? (z as number) : 1
}

function applyZoom() {
  if (!stage || !logicalW || !logicalH) return
  const z = zoomValue()
  stage.scale({ x: z, y: z })
  stage.width(Math.ceil(logicalW * z))
  stage.height(Math.ceil(logicalH * z))
  stage.batchDraw()
}

function applySelection() {
  if (!stage) return
  updateStructureSelection(stage, props.selectedKey, nodeBoxes)
}

function redraw() {
  const el = hostRef.value
  if (!el) return
  stage?.destroy()
  stage = null
  el.innerHTML = ''

  const painted = paintTemperatureChart(props.data, {
    orientation: props.orientation,
    container: el,
    pixelRatio: dpr(),
    interactive: true,
    structure: props.structure ?? undefined,
  })
  stage = painted.stage
  nodeBoxes = painted.nodeBoxes
  logicalW = painted.width
  logicalH = painted.height
  applyZoom()
  applySelection()
}

let redrawTimer: ReturnType<typeof setTimeout> | null = null
function scheduleRedraw() {
  if (redrawTimer != null) clearTimeout(redrawTimer)
  redrawTimer = setTimeout(() => {
    redrawTimer = null
    redraw()
  }, 80)
}

onMounted(redraw)
watch(
  () => [props.data, props.orientation, props.structure],
  scheduleRedraw,
  { deep: true },
)
watch(() => props.selectedKey, applySelection)
watch(() => props.zoom, applyZoom)
onBeforeUnmount(() => {
  if (redrawTimer != null) clearTimeout(redrawTimer)
  stage?.destroy()
  stage = null
  nodeBoxes = null
})

defineExpose({ redraw })
</script>

<template>
  <div class="tc-view">
    <div ref="hostRef" class="tc-view__stage" />
  </div>
</template>

<style scoped>
/* 画板按内容固宽固高；超视口由宿主 NScrollbar 滚动 */
.tc-view {
  display: inline-block;
  vertical-align: top;
  width: fit-content;
  line-height: 0;
  background: transparent;
}
.tc-view__stage {
  display: block;
  background: #fff;
  box-shadow: 0 1px 4px rgb(0 0 0 / 8%);
}
</style>
