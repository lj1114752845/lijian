<script setup lang="ts">
import { computed } from 'vue'
import { NIcon } from 'naive-ui'
import { Female, Male } from '@vicons/ionicons5'
import { resolveStyle, styleToCss } from '../../bedCard/styleRules'
import { isRowEmpty, rowValue } from '../../bedCard/row'
import { useNurseLevelColors } from '../../composables/useNurseLevelColors'
import { useRiskTagColors } from '../../composables/useRiskTagColors'
import type { BedCardRow, BedCardWidget } from '../../types/bedCardLayout'

const { resolveRiskTagBg } = useRiskTagColors()
const { resolveNurseLevelBg, resolveNurseLevelFg } = useNurseLevelColors()

const props = defineProps<{
  widget: BedCardWidget
  row: BedCardRow
  /** 设计模式：空值也显示占位，便于拖拽 */
  design?: boolean
  selected?: boolean
}>()

defineEmits<{
  select: []
}>()

const resolved = computed(() => resolveStyle(props.widget.style, props.row))

const age = computed(() => rowValue(props.row, props.widget.binds?.age ?? 'age'))
const gender = computed(() => rowValue(props.row, props.widget.binds?.gender ?? 'gender'))
const primary = computed(() => rowValue(props.row, props.widget.bind))
const careLevelCode = computed(() =>
  rowValue(props.row, props.widget.binds?.code ?? 'careLevelCode'),
)

const boxStyle = computed(() => {
  const s = { ...resolved.value }
  // 护理级别色以元数据 reserved1 为准（覆盖布局规则里的写死色）
  if (props.widget.type === 'careLevel') {
    const key = careLevelCode.value || primary.value
    if (key) {
      s.background = resolveNurseLevelBg(key)
      s.color = resolveNurseLevelFg(key)
    }
  }
  return {
    left: `${props.widget.x}px`,
    top: `${props.widget.y}px`,
    width: `${props.widget.w}px`,
    height: props.widget.h != null ? `${props.widget.h}px` : undefined,
    ...styleToCss(s),
    boxSizing: 'border-box' as const,
  }
})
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
    case 'careLevel':
    case 'bedNo':
    case 'name':
    case 'cureNo':
    case 'diagnosis':
    case 'admitDate':
    case 'skinTest':
    case 'customText':
      return !isRowEmpty(primary.value)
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
      { selected, design, empty: design && isRowEmpty(primary) && widget.type !== 'ageGender' && widget.type !== 'riskTags' },
    ]"
    :style="boxStyle"
    @pointerdown.stop="$emit('select')"
  >
    <template v-if="widget.type === 'ageGender'">
      <span class="age-inner">
        <NIcon
          class="g-icon"
          :component="gender === 'female' ? Female : Male"
        />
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
      <span class="care-inner">{{ primary || (design ? '护' : '') }}</span>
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
  outline: 1px dashed rgba(30, 80, 160, 0.35);
  cursor: move;
}

.widget.design.empty {
  opacity: 0.55;
  outline-style: dotted;
}

.widget.selected {
  outline: 2px solid var(--color-primary);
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
  width: 1.6em;
  height: 1.6em;
  padding: 0;
  border-radius: 3px;
  background: var(--color-error);
  color: var(--color-on-primary);
  font-size: inherit;
  line-height: 1;
  overflow: hidden;
}

.ph {
  color: var(--color-text-muted);
  font-size: 12px;
}

.text {
  display: block;
  width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
}
</style>
