<script setup lang="ts">
import { computed } from 'vue'
import { resolveStyle, styleToCss } from '../../bedCard/styleRules'
import type { BedCardLayout, BedCardRow, BedCardWidget } from '../../types/bedCardLayout'
import BedCardWidgetView from './BedCardWidgetView.vue'

const props = defineProps<{
  layout: BedCardLayout
  row: BedCardRow
  design?: boolean
  selectedId?: string | null
}>()

const emit = defineEmits<{
  select: [id: string]
  'update-widget': [id: string, patch: Partial<BedCardWidget>]
}>()

const cardCss = computed(() => {
  const s = resolveStyle(props.layout.cardStyle, props.row)
  return {
    width: `${props.layout.width}px`,
    height: `${props.layout.height}px`,
    borderRadius: `${props.layout.borderRadius}px`,
    ...styleToCss(s),
  }
})

function onSelect(id: string) {
  emit('select', id)
}
</script>

<template>
  <div class="bed-canvas" :class="{ design }" :style="cardCss">
    <BedCardWidgetView
      v-for="w in layout.widgets"
      :key="w.id"
      :widget="w"
      :row="row"
      :design="design"
      :selected="selectedId === w.id"
      @select="onSelect(w.id)"
    />
    <slot />
  </div>
</template>

<style scoped>
.bed-canvas {
  position: relative;
  flex-shrink: 0;
  overflow: hidden;
  box-sizing: border-box;
  border: 1px solid rgba(0, 0, 0, 0.08);
  isolation: isolate;
}

.bed-canvas.design {
  box-shadow: 0 0 0 1px rgba(var(--color-primary-rgb), 0.25);
}
</style>
