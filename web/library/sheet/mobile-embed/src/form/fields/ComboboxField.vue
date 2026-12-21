<script setup lang="ts">
import { computed, ref } from 'vue'
import { Field, Popup, Picker } from 'vant'
import {
  applyComboboxPick,
  readComboboxPickMode,
  type Flag,
} from '@sheet/core'
import type { FieldViewModel } from '../useSheetEngine'

/**
 * Combobox：自由输入 + 底部列表快捷填。
 * 落库 value=text；选择按 ext.ComboboxPickMode 替换或追加。
 */
const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

const showPicker = ref(false)
const locked = computed(() => props.disabled === 1 || props.readonly === 1)
const pickMode = computed(() => readComboboxPickMode(props.vm.item.ext))
const columns = computed(() =>
  props.vm.options.map((o) => ({ text: o.text, value: o.text })),
)
const hasOptions = computed(() => props.vm.options.length > 0)

function commit(text: string): void {
  const val = text === '' ? null : text
  emit('update', val, val)
}

function onInput(v: string): void {
  commit(v ?? '')
}

function onPickConfirm({
  selectedOptions,
}: {
  selectedOptions: Array<{ text?: string; value?: string }>
}): void {
  showPicker.value = false
  const pick = String(selectedOptions[0]?.text ?? selectedOptions[0]?.value ?? '').trim()
  if (!pick) return
  commit(applyComboboxPick(props.vm.data.value, pick, pickMode.value))
}
</script>

<template>
  <div class="combo">
    <Field
      :model-value="props.vm.data.value ?? ''"
      :disabled="locked"
      :readonly="false"
      :placeholder="String(props.vm.item.placeholder || '可输入或选择')"
      clearable
      @update:model-value="onInput"
      @clear="commit('')"
    >
      <template v-if="hasOptions && !locked" #button>
        <span class="combo-pick" @click.stop="showPicker = true">选择</span>
      </template>
    </Field>
    <Popup v-model:show="showPicker" position="bottom" round>
      <Picker :columns="columns" @confirm="onPickConfirm" @cancel="showPicker = false" />
    </Popup>
  </div>
</template>

<style scoped>
.combo-pick {
  color: #2080f0;
  font-size: 14px;
  padding: 0 4px;
}
</style>
