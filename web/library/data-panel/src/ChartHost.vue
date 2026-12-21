<script setup lang="ts">
import {
  computed,
  inject,
  nextTick,
  onBeforeUnmount,
  onMounted,
  provide,
  ref,
  watch,
  type Ref,
} from 'vue'
import { use } from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import { BarChart, LineChart, PieChart } from 'echarts/charts'
import {
  GraphicComponent,
  GridComponent,
  LegendComponent,
  TooltipComponent,
} from 'echarts/components'
import VChart, { THEME_KEY } from 'vue-echarts'
import { DATA_PANEL_EDITING_KEY } from './host'

use([
  CanvasRenderer,
  BarChart,
  LineChart,
  PieChart,
  GridComponent,
  LegendComponent,
  TooltipComponent,
  GraphicComponent,
])

provide(THEME_KEY, undefined)

const props = defineProps<{
  /** 完整 ECharts option（不做图型校验） */
  option: Record<string, unknown>
}>()

const opt = computed(() => props.option)
const wrapRef = ref<HTMLElement | null>(null)
const chartRef = ref<{ resize: () => void } | null>(null)
const editing = inject<Ref<boolean>>(DATA_PANEL_EDITING_KEY, ref(false))
/** 编辑缩放时关掉库内 autoresize，改由下方 ResizeObserver 统一 resize */
const autoresize = computed(() => !editing.value)

function tryResize() {
  const el = wrapRef.value
  if (!el) return
  if (el.clientWidth <= 0 || el.clientHeight <= 0) return
  chartRef.value?.resize()
}

let ro: ResizeObserver | null = null

onMounted(() => {
  void nextTick(() => tryResize())
  if (typeof ResizeObserver === 'undefined') return
  ro = new ResizeObserver(() => tryResize())
  if (wrapRef.value) ro.observe(wrapRef.value)
})

onBeforeUnmount(() => {
  ro?.disconnect()
  ro = null
})

watch(
  () => props.option,
  () => {
    void nextTick(() => tryResize())
  },
)

watch(editing, () => {
  void nextTick(() => tryResize())
})
</script>

<template>
  <div ref="wrapRef" class="dp-chart-host">
    <VChart ref="chartRef" class="dp-chart" :option="opt" :autoresize="autoresize" />
  </div>
</template>

<style scoped>
.dp-chart-host {
  width: 100%;
  height: 100%;
  min-height: 120px;
  min-width: 0;
}
.dp-chart {
  width: 100%;
  height: 100%;
  min-height: 120px;
}
</style>
