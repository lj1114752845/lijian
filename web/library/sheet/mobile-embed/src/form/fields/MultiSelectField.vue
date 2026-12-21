<script setup lang="ts">
import { computed } from 'vue'
import { CheckboxGroup, Checkbox, Field } from 'vant'
import type { Flag } from '@sheet/core'
import { composeChoice, isFlagOn, parseCodes } from '@sheet/core'
import type { FieldViewModel } from '../useSheetEngine'

const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{
  update: [value: string | null, text?: string | null, additionalText?: string | null]
}>()

const locked = computed(() => props.disabled === 1 || props.readonly === 1)
const selected = computed(() => parseCodes(props.vm.data.value))
const hasAdditional = computed(() =>
  props.vm.options.some((o) => selected.value.includes(o.value) && isFlagOn(o.allowAdditional)),
)

function emitChoice(codes: string[], additionalText: string | null): void {
  if (!codes.length) {
    emit('update', null, null, null)
    return
  }
  const snap = composeChoice(props.vm.options, codes, additionalText)
  emit('update', snap.value, snap.text, snap.additionalText)
}
</script>

<template>
  <div class="choice-stack">
    <CheckboxGroup
      :model-value="selected"
      direction="vertical"
      :disabled="locked"
      @update:model-value="(v: string[]) => emitChoice(v, null)"
    >
      <Checkbox
        v-for="o in props.vm.options"
        :key="o.value"
        :name="o.value"
        shape="square"
        class="choice-item"
      >
        {{ o.text }}
      </Checkbox>
    </CheckboxGroup>
    <Field
      v-if="hasAdditional"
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
.choice-item {
  margin: 6px 0;
  padding: 4px 0;
}
.choice-note {
  margin-top: 8px;
  padding: 0;
  background: transparent;
}
</style>
