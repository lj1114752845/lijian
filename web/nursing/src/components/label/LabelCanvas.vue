<script setup lang="ts">
import { computed } from 'vue'
import { mmToPx } from '../../label/mm'
import type { LabelLayout, LabelRow } from '../../types/labelLayout'
import LabelWidgetView from './LabelWidgetView.vue'

const props = defineProps<{
  layout: LabelLayout
  row: LabelRow
  design?: boolean
  selectedId?: string | null
  /** px=设计器预览；mm=打印/精确尺寸 */
  unit?: 'px' | 'mm'
}>()

const emit = defineEmits<{
  select: [id: string]
}>()

const canvasStyle = computed(() => {
  const u = props.unit === 'mm' ? 'mm' : 'px'
  const w = u === 'mm' ? props.layout.widthMm : mmToPx(props.layout.widthMm)
  const h = u === 'mm' ? props.layout.heightMm : mmToPx(props.layout.heightMm)
  return {
    width: `${w}${u}`,
    height: `${h}${u}`,
  }
})

function onSelect(id: string) {
  emit('select', id)
}
</script>

<template>
  <div class="label-canvas" :class="{ design }" :style="canvasStyle">
    <LabelWidgetView
      v-for="w in layout.widgets"
      :key="w.id"
      :widget="w"
      :row="row"
      :design="design"
      :selected="selectedId === w.id"
      :unit="unit ?? 'px'"
      @select="onSelect(w.id)"
    />
    <slot />
  </div>
</template>

<style scoped>
.label-canvas {
  position: relative;
  flex-shrink: 0;
  overflow: hidden;
  box-sizing: border-box;
  background: #fff;
  border: 1px solid rgba(0, 0, 0, 0.12);
}

.label-canvas.design {
  box-shadow: 0 0 0 1px rgba(var(--color-primary-rgb), 0.25);
}
</style>
