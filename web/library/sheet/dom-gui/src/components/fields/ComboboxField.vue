<script setup lang="ts">
import { computed, ref } from 'vue'
import { NInput, NSelect } from 'naive-ui'

import {
  applyComboboxPick,
  readComboboxPickMode,
  type Flag,
} from '@sheet/core'

import type { FieldViewModel } from '../../composables/fieldTypes'

/**
 * Combobox：自由输入 + 旁路选项快捷填（勿用 AutoComplete，append 会被选中值先整段盖掉）。
 * 落库 value=text=整段自由文本；ext.ComboboxPickMode = replace | append。
 */
const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

const pickKey = ref(0)
const locked = computed(() => props.disabled === 1 || props.readonly === 1)
const pickMode = computed(() => readComboboxPickMode(props.vm.item.ext))
const pickOptions = computed(() =>
  props.vm.options.map((o) => ({ label: o.text, value: o.text })),
)

function commit(text: string): void {
  const val = text === '' ? null : text
  emit('update', val, val)
}

function onInput(v: string): void {
  commit(v ?? '')
}

function onPick(v: string | null): void {
  if (v == null || v === '') return
  commit(applyComboboxPick(props.vm.data.value, v, pickMode.value))
  // 重置下拉，允许连续选同一项（append）
  pickKey.value += 1
}
</script>

<template>
  <div class="combo">
    <n-input
      class="combo-input"
      :value="props.vm.data.value ?? ''"
      :placeholder="String(props.vm.item.placeholder ?? '可输入或选择')"
      :readonly="readonly === 1"
      :disabled="disabled === 1"
      clearable
      @update:value="onInput"
    />
    <n-select
      v-if="pickOptions.length > 0"
      :key="pickKey"
      class="combo-pick"
      :value="null"
      :options="pickOptions"
      :disabled="locked"
      :placeholder="pickMode === 'append' ? '追加…' : '填入…'"
      filterable
      clearable
      @update:value="onPick"
    />
  </div>
</template>

<style scoped>
.combo {
  display: flex;
  gap: 6px;
  width: 100%;
  align-items: center;
}
.combo-input {
  flex: 1;
  min-width: 0;
}
.combo-pick {
  width: 108px;
  flex-shrink: 0;
}
</style>
