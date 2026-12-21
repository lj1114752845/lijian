<script setup lang="ts">
import { computed } from 'vue'
import BedCardWidgetView from './BedCardWidgetView.vue'
import { resolveStyle, styleToCss } from './styleRules'
import type { BedCardLayout, BedCardRow } from './types'

const props = defineProps<{
  layout: BedCardLayout
  row: BedCardRow
  design?: boolean
  selectedId?: string | null
  /** 等比缩放（看板缩略） */
  scale?: number
}>()

const emit = defineEmits<{
  select: [id: string]
}>()

const scale = computed(() => props.scale ?? 1)

const cardCss = computed(() => {
  const s = resolveStyle(props.layout.cardStyle, props.row)
  return {
    width: `${props.layout.width}px`,
    height: `${props.layout.height}px`,
    borderRadius: `${props.layout.borderRadius}px`,
    transform: scale.value !== 1 ? `scale(${scale.value})` : undefined,
    transformOrigin: 'top left',
    ...styleToCss(s),
  }
})

const wrapStyle = computed(() => {
  if (scale.value === 1) return undefined
  return {
    width: `${props.layout.width * scale.value}px`,
    height: `${props.layout.height * scale.value}px`,
  }
})

function onSelect(id: string) {
  emit('select', id)
}
</script>

<template>
  <div class="bed-wrap" :style="wrapStyle">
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
  </div>
</template>

<style scoped>
.bed-wrap {
  flex-shrink: 0;
}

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
