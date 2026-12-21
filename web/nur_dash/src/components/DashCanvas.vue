<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { bindDashInteract } from '../grid/interactBind'
import { useDashStore } from '../composables/useDashStore'
import type { GridRect } from '../model/types'
import DashPanel from './DashPanel.vue'

const {
  app,
  mode,
  selectedPanelId,
  activePage,
  selectPanel,
  updatePanelRect,
} = useDashStore()

const canvasEl = ref<HTMLElement | null>(null)
const width = ref(0)
const height = ref(0)
let ro: ResizeObserver | null = null
let unbind: (() => void) | null = null

const page = computed(() => activePage.value)
const common = computed(() => app.value.common)

function measure() {
  const el = canvasEl.value
  if (!el) return
  width.value = el.clientWidth
  height.value = el.clientHeight
}

/** 画布就绪后只绑一次；用官方 selector，面板增删不用重绑 */
function ensureInteract() {
  if (unbind) return
  const el = canvasEl.value
  if (!el || el.clientWidth <= 0 || el.clientHeight <= 0) return

  unbind = bindDashInteract(el, {
    getCols: () => common.value.cols,
    getRows: () => common.value.rows,
    getMargin: () => common.value.margin,
    isEdit: () => mode.value === 'edit',
    onSelect: (id) => selectPanel(id),
    onCommit: (id, rect: GridRect) => updatePanelRect(id, rect),
  })
}

onMounted(() => {
  const el = canvasEl.value
  if (!el) return
  measure()
  ensureInteract()
  ro = new ResizeObserver(() => {
    measure()
    ensureInteract()
  })
  ro.observe(el)
})

onBeforeUnmount(() => {
  unbind?.()
  unbind = null
  ro?.disconnect()
  ro = null
})

function onBlankPointer() {
  selectPanel(null)
}

const gridStyle = computed(() => {
  if (mode.value !== 'edit' || width.value <= 0) return undefined
  const cw = width.value / common.value.cols
  const ch = height.value / common.value.rows
  return {
    backgroundImage: `
      linear-gradient(to right, var(--grid-line) 1px, transparent 1px),
      linear-gradient(to bottom, var(--grid-line) 1px, transparent 1px)
    `,
    backgroundSize: `${cw}px ${ch}px`,
  }
})
</script>

<template>
  <div
    ref="canvasEl"
    class="dash-canvas"
    :class="{ 'is-edit': mode === 'edit' }"
    :style="gridStyle"
    @pointerdown.self="onBlankPointer"
  >
    <div v-if="page && page.panels.length === 0" class="dash-canvas__empty">
      <p>{{ mode === 'edit' ? '白板 · 点右下角添加面板' : '本页暂无面板' }}</p>
    </div>
    <DashPanel
      v-for="panel in page?.panels ?? []"
      :key="panel.id"
      :panel="panel"
      :mode="mode"
      :selected="selectedPanelId === panel.id"
      :cols="common.cols"
      :rows="common.rows"
      :margin="common.margin"
      :container-width="width"
      :container-height="height"
      @select="selectPanel"
    />
  </div>
</template>

<style scoped>
.dash-canvas {
  position: relative;
  flex: 1 1 auto;
  min-height: 0;
  width: 100%;
  overflow: hidden;
  background: var(--canvas-bg);
}

.dash-canvas.is-edit {
  cursor: default;
}

.dash-canvas__empty {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  pointer-events: none;
  color: var(--text-muted);
  font-size: 14px;
}
</style>
