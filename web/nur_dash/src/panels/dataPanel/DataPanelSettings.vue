<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { NInput, NText } from 'naive-ui'
import type { DashDataPanelConfig } from './types'

const props = defineProps<{
  config: DashDataPanelConfig
  kind: 'chart' | 'table'
}>()

const emit = defineEmits<{
  'update:config': [DashDataPanelConfig]
}>()

const parseText = ref(props.config.parse)
const toolbarText = ref(
  props.config.toolbar?.length ? JSON.stringify(props.config.toolbar, null, 2) : '',
)
const styleText = ref(
  props.config.style ? JSON.stringify(props.config.style, null, 2) : '',
)
const toolbarError = ref('')
const styleError = ref('')

watch(
  () => props.config,
  (c) => {
    parseText.value = c.parse
    toolbarText.value = c.toolbar?.length ? JSON.stringify(c.toolbar, null, 2) : ''
    styleText.value = c.style ? JSON.stringify(c.style, null, 2) : ''
    toolbarError.value = ''
    styleError.value = ''
  },
)

const parseHint = computed(() =>
  props.kind === 'table'
    ? 'parse → { columns, rows }；输入 { rows, args }'
    : 'parse → ECharts option；输入 { rows, args }',
)

function patch(partial: Partial<DashDataPanelConfig>) {
  emit('update:config', { ...props.config, ...partial })
}

function onParse(v: string) {
  parseText.value = v
  patch({ parse: v })
}

function onToolbar(v: string) {
  toolbarText.value = v
  const t = v.trim()
  if (!t) {
    toolbarError.value = ''
    const next = { ...props.config }
    delete next.toolbar
    emit('update:config', next)
    return
  }
  try {
    const parsed = JSON.parse(t) as unknown
    if (!Array.isArray(parsed)) {
      toolbarError.value = 'toolbar 须为数组'
      return
    }
    toolbarError.value = ''
    patch({ toolbar: parsed as DashDataPanelConfig['toolbar'] })
  } catch {
    toolbarError.value = 'toolbar JSON 无法解析'
  }
}

function onStyle(v: string) {
  styleText.value = v
  const t = v.trim()
  if (!t) {
    styleError.value = ''
    const next = { ...props.config }
    delete next.style
    emit('update:config', next)
    return
  }
  try {
    const parsed = JSON.parse(t) as unknown
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      styleError.value = 'style 须为对象'
      return
    }
    styleError.value = ''
    patch({ style: parsed as DashDataPanelConfig['style'] })
  } catch {
    styleError.value = 'style JSON 无法解析'
  }
}
</script>

<template>
  <div class="dp-settings">
    <div class="field">
      <NText depth="3" class="lab">{{ parseHint }}</NText>
      <NInput
        type="textarea"
        size="small"
        :rows="8"
        :value="parseText"
        @update:value="onParse"
      />
    </div>
    <div class="field">
      <NText depth="3" class="lab">toolbar（JSON，可选）</NText>
      <NInput
        type="textarea"
        size="small"
        :rows="4"
        :value="toolbarText"
        placeholder='[{"key":"period","type":"dateRange","defaultDays":7}]'
        @update:value="onToolbar"
      />
      <NText v-if="toolbarError" type="error" style="font-size: 12px">{{ toolbarError }}</NText>
    </div>
    <div v-if="kind === 'table'" class="field">
      <NText depth="3" class="lab">style（JSON，可选；表头独立，正文 单元格>行>列）</NText>
      <NInput
        type="textarea"
        size="small"
        :rows="5"
        :value="styleText"
        @update:value="onStyle"
      />
      <NText v-if="styleError" type="error" style="font-size: 12px">{{ styleError }}</NText>
    </div>
  </div>
</template>

<style scoped>
.dp-settings {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.lab {
  font-size: 12px;
}
</style>
