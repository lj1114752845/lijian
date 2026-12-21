<script setup lang="ts">
import { computed, ref } from 'vue'
import { Field, Popup, Picker } from 'vant'
import type { Flag } from '@sheet/core'
import type { FieldViewModel } from '../useSheetEngine'

const props = defineProps<{ vm: FieldViewModel; readonly: Flag; disabled?: Flag }>()
const emit = defineEmits<{ update: [value: string | null, text?: string | null] }>()

const show = ref(false)
const locked = computed(() => props.disabled === 1 || props.readonly === 1)
const columns = computed(() => props.vm.options.map((o) => ({ text: o.text, value: o.value })))
const display = computed(() => props.vm.data.text || props.vm.data.value || '')

function onConfirm({ selectedOptions }: { selectedOptions: Array<{ text?: string; value?: string }> }): void {
  const opt = selectedOptions[0]
  show.value = false
  if (!opt?.value) {
    emit('update', null, null)
    return
  }
  emit('update', String(opt.value), String(opt.text ?? opt.value))
}

function onClear(): void {
  emit('update', null, null)
}
</script>

<template>
  <div>
    <Field
      is-link
      readonly
      :model-value="display"
      :disabled="locked"
      :placeholder="String(props.vm.item.placeholder || '请选择')"
      clearable
      @click="!locked && (show = true)"
      @clear="onClear"
    />
    <Popup v-model:show="show" position="bottom" round>
      <Picker
        :columns="columns"
        @confirm="onConfirm"
        @cancel="show = false"
      />
    </Popup>
  </div>
</template>
