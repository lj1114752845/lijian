<script setup lang="ts">
import { computed, inject, onMounted, reactive, watch } from 'vue'
import { NDatePicker, NRadioButton, NRadioGroup, NSelect } from 'naive-ui'
import { DATA_PANEL_HOST_KEY, type DataPanelHost } from './host'
import type { DataPanelToolbarControl, DataPanelToolbarOption } from './types'
import { applyDateRangeParams, packRangeValue, parseRangeValue } from './toolbarDateRange'
import { loadToolbarOptions } from './toolbarOptions'

const props = defineProps<{
  controls: DataPanelToolbarControl[]
  modelValue: Record<string, string>
}>()

const emit = defineEmits<{
  'update:modelValue': [Record<string, string>]
}>()

const host = inject<DataPanelHost | null>(DATA_PANEL_HOST_KEY, null)

const resolvedOptions = reactive<Record<string, DataPanelToolbarOption[]>>({})
const loadingKeys = reactive<Record<string, boolean>>({})

function setKey(key: string, value: string) {
  if (props.modelValue[key] === value) return
  emit('update:modelValue', { ...props.modelValue, [key]: value })
}

function setDateRange(key: string, packed: string) {
  if (props.modelValue[key] === packed) return
  const next = { ...props.modelValue }
  applyDateRangeParams(next, key, packed)
  emit('update:modelValue', next)
}

function optionsOf(c: DataPanelToolbarControl): DataPanelToolbarOption[] {
  return resolvedOptions[c.key] ?? c.options ?? []
}

async function loadOne(c: DataPanelToolbarControl) {
  const staticOpts = c.options ?? []
  if (!c.optionsFrom) {
    resolvedOptions[c.key] = staticOpts
    return
  }
  if (!host) {
    resolvedOptions[c.key] = staticOpts.length
      ? staticOpts
      : [{ label: '未注入 Host', value: props.modelValue[c.key] ?? '' }]
    return
  }
  loadingKeys[c.key] = true
  try {
    const remote = await loadToolbarOptions(host, c.optionsFrom)
    resolvedOptions[c.key] = [...staticOpts, ...remote]
  } catch {
    resolvedOptions[c.key] = staticOpts.length
      ? staticOpts
      : [{ label: '加载失败', value: props.modelValue[c.key] ?? '' }]
  } finally {
    loadingKeys[c.key] = false
  }
}

async function loadAll() {
  await Promise.all(props.controls.map((c) => loadOne(c)))
}

onMounted(() => void loadAll())
watch(
  () =>
    props.controls
      .map((c) => `${c.key}:${c.type}:${JSON.stringify(c.optionsFrom ?? null)}`)
      .join('|'),
  () => void loadAll(),
)

function rangeTs(c: DataPanelToolbarControl): [number, number] | null {
  const packed = parseRangeValue(props.modelValue[c.key])
  if (!packed) return null
  const a = Date.parse(`${packed[0]}T00:00:00`)
  const b = Date.parse(`${packed[1]}T00:00:00`)
  if (Number.isNaN(a) || Number.isNaN(b)) return null
  return [a, b]
}

function onRangeUpdate(key: string, v: [number, number] | null) {
  if (!v) return
  const start = new Date(v[0])
  const end = new Date(v[1])
  const ymd = (d: Date) => {
    const y = d.getFullYear()
    const m = String(d.getMonth() + 1).padStart(2, '0')
    const day = String(d.getDate()).padStart(2, '0')
    return `${y}-${m}-${day}`
  }
  setDateRange(key, packRangeValue(ymd(start), ymd(end)))
}

const hasControls = computed(() => props.controls.length > 0)
</script>

<template>
  <div v-if="hasControls" class="dp-tb" @mousedown.stop @pointerdown.stop>
    <template v-for="c in controls" :key="c.key">
      <NRadioGroup
        v-if="c.type === 'segmented'"
        :value="modelValue[c.key]"
        size="small"
        @update:value="(v: string) => setKey(c.key, v)"
      >
        <NRadioButton v-for="o in optionsOf(c)" :key="`${o.value}::${o.label}`" :value="o.value">
          {{ o.label }}
        </NRadioButton>
      </NRadioGroup>

      <NSelect
        v-else-if="c.type === 'select'"
        :value="modelValue[c.key]"
        size="small"
        :options="optionsOf(c).map((o) => ({ label: o.label, value: o.value }))"
        :loading="!!loadingKeys[c.key]"
        :consistent-menu-width="false"
        style="min-width: 110px; max-width: 160px"
        @update:value="(v: string) => setKey(c.key, v)"
      />

      <NDatePicker
        v-else-if="c.type === 'dateRange'"
        type="daterange"
        size="small"
        :clearable="false"
        :value="rangeTs(c)"
        style="width: 220px"
        @update:value="(v: [number, number] | null) => onRangeUpdate(c.key, v)"
      />
    </template>
  </div>
</template>

<style scoped>
.dp-tb {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex: 1 1 auto;
  min-width: 0;
  justify-content: flex-end;
  margin-right: 4px;
  flex-wrap: wrap;
}
</style>
