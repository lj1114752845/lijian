<script setup lang="ts">
import { computed } from 'vue'
import { RadioGroup, Radio, Field } from 'vant'
import type { Flag } from '@sheet/core'
import { composeChoice, isFlagOn, parseCodes } from '@sheet/core'
import type { FieldViewModel } from '../useSheetEngine'

const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{
  update: [value: string | null, text?: string | null, additionalText?: string | null]
}>()

const locked = computed(() => props.disabled === 1 || props.readonly === 1)
const selected = computed(() => props.vm.data.value)
const selectedOpt = computed(
  () => props.vm.options.find((o) => o.value === selected.value) ?? null,
)
const showNote = computed(() => isFlagOn(selectedOpt.value?.allowAdditional))
const compact = computed(
  () =>
    props.vm.options.length > 0 &&
    props.vm.options.length <= 4 &&
    props.vm.options.every((o) => (o.text || '').trim().length <= 14),
)

function emitChoice(code: string | null, additionalText: string | null): void {
  if (code === null) {
    emit('update', null, null, null)
    return
  }
  const snap = composeChoice(props.vm.options, parseCodes(code), additionalText)
  emit('update', snap.value, snap.text, snap.additionalText)
}
</script>

<template>
  <div class="choice-stack">
    <RadioGroup
      :model-value="selected"
      :direction="compact ? 'horizontal' : 'vertical'"
      :disabled="locked"
      @update:model-value="(v: string) => emitChoice(v, null)"
    >
      <Radio
        v-for="o in props.vm.options"
        :key="o.value"
        :name="o.value"
        class="choice-item"
      >
        {{ o.text }}
      </Radio>
    </RadioGroup>
    <Field
      v-if="showNote"
      class="choice-note"
      :model-value="props.vm.data.additionalText ?? ''"
      :readonly="readonly === 1"
      :disabled="disabled === 1"
      placeholder="补充说明"
      @update:model-value="(v: string) => emitChoice(selected, v)"
    />
  </div>
</template>

<style scoped>
.choice-stack {
  width: 100%;
}
.choice-stack :deep(.van-radio-group--horizontal) {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 18px;
}
.choice-item {
  margin: 4px 0;
  padding: 2px 0;
}
.choice-note {
  margin-top: 8px;
  padding: 0;
  background: transparent;
}
</style>
