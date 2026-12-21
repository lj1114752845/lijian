<script setup lang="ts">
import { Female, Male } from '@vicons/ionicons5'
import { NIcon } from 'naive-ui'
import { computed } from 'vue'
import { useRiskTagColors } from '../../../composables/useRiskTagColors'
import { useNurseLevelColors } from '../../../composables/useNurseLevelColors'
import { isRowEmpty, rowValue } from './row'
import { resolveStyle, styleToCss } from './styleRules'
import type { BedCardRow, BedCardWidget } from './types'

const props = defineProps<{
  widget: BedCardWidget
  row: BedCardRow
  design?: boolean
  selected?: boolean
}>()

defineEmits<{
  select: []
}>()

const { resolveRiskTagBg } = useRiskTagColors()
const { resolveNurseLevelBg, resolveNurseLevelFg, resolveNurseLevelName } = useNurseLevelColors()
const resolved = computed(() => resolveStyle(props.widget.style, props.row))

// 09-H1：护理级别码→元数据文案/配色（与护理 PC/平台对齐），不再原样透传 SPECIAL/I/II/III
const careLevelCode = computed(() => rowValue(props.row, props.widget.binds?.code ?? 'careLevelCode'))
const careLevelName = computed(() =>
  resolveNurseLevelName(careLevelCode.value, rowValue(props.row, props.widget.bind)),
)
const careLevelStyle = computed(() => ({
  background: resolveNurseLevelBg(careLevelCode.value),
  color: resolveNurseLevelFg(careLevelCode.value),
}))

const boxStyle = computed(() => {
  const s = resolved.value
  return {
    left: `${props.widget.x}px`,
    top: `${props.widget.y}px`,
    width: `${props.widget.w}px`,
    height: props.widget.h != null ? `${props.widget.h}px` : undefined,
    ...styleToCss(s),
    boxSizing: 'border-box' as const,
  }
})

const age = computed(() => rowValue(props.row, props.widget.binds?.age ?? 'age'))
const gender = computed(() => rowValue(props.row, props.widget.binds?.gender ?? 'gender'))
const primary = computed(() => rowValue(props.row, props.widget.bind))
const riskItems = computed(() => {
  const raw = primary.value
  if (!raw) return []
  const sep = props.widget.separator || ','
  return raw
    .split(sep)
    .map((s) => s.trim())
    .filter(Boolean)
})

const visible = computed(() => {
  if (props.design) return true
  switch (props.widget.type) {
    case 'ageGender':
      return !isRowEmpty(age.value)
    case 'riskTags':
      return riskItems.value.length > 0
    default:
      return !isRowEmpty(primary.value)
  }
})

const emptyPlaceholder = computed(() => {
  if (!props.design) return ''
  if (props.widget.type === 'ageGender') return age.value || '年龄'
  if (props.widget.type === 'riskTags') return riskItems.value.length ? '' : '风险标'
  return primary.value || props.widget.label || props.widget.bind || props.widget.type
})
</script>

<template>
  <div
    v-if="visible"
    class="widget"
    :data-widget-id="widget.id"
    :class="[
      `type-${widget.type}`,
      {
        selected,
        design,
        empty:
          design &&
          isRowEmpty(primary) &&
          widget.type !== 'ageGender' &&
          widget.type !== 'riskTags',
      },
    ]"
    :style="boxStyle"
    @pointerdown.stop="$emit('select')"
  >
    <template v-if="widget.type === 'ageGender'">
      <span class="age-inner">
        <NIcon class="g-icon" :component="gender === 'female' ? Female : Male" />
        {{ age || (design ? '年龄' : '') }}
      </span>
    </template>
    <template v-else-if="widget.type === 'riskTags'">
      <div class="risk-row">
        <span
          v-for="(tag, i) in riskItems"
          :key="`${tag}-${i}`"
          class="risk-tag"
          :style="{ background: resolveRiskTagBg(tag) }"
        >{{ tag }}</span>
        <span v-if="design && !riskItems.length" class="ph">风险标</span>
      </div>
    </template>
    <template v-else-if="widget.type === 'careLevel'">
      <span class="care-inner" :style="careLevelStyle">{{ careLevelName || (design ? '护' : '') }}</span>
    </template>
    <template v-else>
      <span class="text">{{ primary || emptyPlaceholder }}</span>
    </template>
  </div>
</template>

<style scoped>
.widget {
  position: absolute;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
  cursor: default;
  user-select: none;
}

.widget.design {
  outline: 1px dashed rgba(var(--color-primary-rgb), 0.35);
  cursor: move;
}

.widget.design.empty {
  opacity: 0.55;
  outline-style: dotted;
}

.widget.selected {
  outline: 2px solid var(--accent);
  outline-offset: 1px;
  z-index: 5;
}

.age-inner {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  width: 100%;
  height: 100%;
  justify-content: center;
}

.g-icon {
  font-size: 1.1em;
}

.care-inner {
  display: grid;
  place-items: center;
  width: 100%;
  height: 100%;
}

.risk-row {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  align-items: center;
  height: 100%;
}

.risk-tag {
  display: inline-grid;
  place-items: center;
  box-sizing: border-box;
  min-width: 1.4em;
  height: 1.4em;
  padding: 0 3px;
  border-radius: 3px;
  background: var(--color-error);
  color: #fff;
  font-size: inherit;
  line-height: 1;
}

.ph {
  color: var(--text-muted);
  font-size: 12px;
}

.text {
  display: block;
  width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
}
</style>
