<script setup lang="ts">
import { ref, watch } from 'vue'
import { NButton, NCheckbox, NCheckboxGroup, NInputNumber, NModal, NSelect, NSpace } from 'naive-ui'
import type { CareMeasureItem, CareMeasurePrompt } from '../../api/careMeasures'
import {
  CUSTOM_MEASURE_GENERATE_COUNT,
  isCustomGenerateCount,
  isIntervalMeasure,
  measureFreqOptions,
  measureGenerateCountOptions,
  measureReplacementNotice,
  measureStateClass,
} from './useAssessMeasurePrompt'

const props = defineProps<{
  show: boolean
  prompt: CareMeasurePrompt | null
  selectedCodes: string[]
  freqByCode: Record<string, string>
  generateCountByCode: Record<string, number | null>
  applying: boolean
}>()

const emit = defineEmits<{
  'update:show': [value: boolean]
  'update:selectedCodes': [value: string[]]
  'update:freqByCode': [value: Record<string, string>]
  'update:generateCountByCode': [value: Record<string, number | null>]
  confirm: []
  skip: []
}>()

const pendingExistingSelection = ref<{ item: CareMeasureItem; codes: string[] } | null>(null)

watch(() => props.show, (visible) => {
  if (!visible) pendingExistingSelection.value = null
})

function onShowUpdate(v: boolean) {
  if (props.applying && !v) return
  emit('update:show', v)
}

function onSelectedUpdate(v: Array<string | number>) {
  if (props.applying) return
  const codes = v.map((x) => String(x))
  const addedExisting = codes.find((code) => {
    if (props.selectedCodes.includes(code)) return false
    return props.prompt?.items.find((item) => item.itemCode === code)?.exists === true
  })
  const item = props.prompt?.items.find((it) => it.itemCode === addedExisting)
  if (item) {
    pendingExistingSelection.value = { item, codes }
    return
  }
  emit('update:selectedCodes', codes)
}

function confirmExistingSelection() {
  const pending = pendingExistingSelection.value
  if (!pending) return
  emit('update:selectedCodes', pending.codes)
  pendingExistingSelection.value = null
}

function cancelExistingSelection() {
  pendingExistingSelection.value = null
}

function isInterval(item: CareMeasureItem) {
  return isIntervalMeasure({ ...item, freq: props.freqByCode[item.itemCode] || item.freq })
}

function onGenerateCountUpdate(code: string, value: number | null) {
  if (props.applying) return
  emit('update:generateCountByCode', { ...props.generateCountByCode, [code]: value })
}

function onGenerateCountChoice(code: string, value: number) {
  onGenerateCountUpdate(code, value === CUSTOM_MEASURE_GENERATE_COUNT ? null : value)
}

function onFrequencyUpdate(item: CareMeasureItem, freq: string) {
  if (props.applying) return
  emit('update:freqByCode', { ...props.freqByCode, [item.itemCode]: freq })
  if (isIntervalMeasure({ ...item, freq }) && props.generateCountByCode[item.itemCode] == null) {
    onGenerateCountUpdate(item.itemCode, item.execLimit ?? -1)
  }
}
</script>

<template>
  <NModal
    :show="show"
    @update:show="onShowUpdate"
    preset="card"
    :title="prompt?.tplName || '护理措施'"
    style="width: 560px"
    :mask-closable="false"
    :close-on-esc="false"
    :closable="!applying"
  >
    <p class="measure-prompt-tip">
      该病人{{ prompt?.reason || '达到风险' }}，默认措施已执行。已有措施默认不勾选；明确勾选已有措施将按本次配置重新开立，未勾选的旧措施仍保留。
    </p>
    <NCheckboxGroup :value="selectedCodes" :disabled="applying" @update:value="onSelectedUpdate">
      <div class="measure-prompt-list">
        <div
          v-for="item in prompt?.items || []"
          :key="item.itemCode"
          class="measure-prompt-row"
        >
          <div class="measure-prompt-main">
            <NCheckbox :value="item.itemCode" :label="item.itemName" :disabled="applying" />
            <div class="measure-prompt-stats">
              <span>已有该措施：<strong :class="measureStateClass(item.exists)">{{ item.exists ? '是' : '否' }}</strong></span>
              <span class="measure-prompt-separator">｜</span>
              <span>已有执行记录：<strong :class="measureStateClass(item.executed)">{{ item.executed ? '是' : '否' }}</strong></span>
              <span v-if="item.active" class="measure-prompt-active">｜生效中，勾选将重开</span>
            </div>
          </div>
          <div v-if="(item.execType || 'patrol') === 'patrol'" class="measure-prompt-controls">
            <NSelect
              :value="freqByCode[item.itemCode]"
              class="measure-freq-select"
              size="small"
              :options="measureFreqOptions(item.freq)"
              :disabled="applying || !selectedCodes.includes(item.itemCode)"
              filterable
              tag
              placeholder="频次"
              @update:value="(v: string) => onFrequencyUpdate(item, v)"
            />
            <div v-if="isInterval(item)" class="measure-count-block">
              <div class="measure-count-field">
                <span>生成次数</span>
                <NSelect
                  :value="generateCountByCode[item.itemCode] ?? CUSTOM_MEASURE_GENERATE_COUNT"
                  class="measure-count-select"
                  size="small"
                  :options="measureGenerateCountOptions(generateCountByCode[item.itemCode])"
                  :disabled="applying || !selectedCodes.includes(item.itemCode)"
                  @update:value="(v: number) => onGenerateCountChoice(item.itemCode, v)"
                />
              </div>
              <NInputNumber
                v-if="isCustomGenerateCount(generateCountByCode[item.itemCode])"
                :value="generateCountByCode[item.itemCode]"
                :min="1"
                :precision="0"
                :disabled="applying || !selectedCodes.includes(item.itemCode)"
                size="small"
                placeholder="输入次数"
                @update:value="(v: number | null) => onGenerateCountUpdate(item.itemCode, v)"
              />
            </div>
          </div>
        </div>
      </div>
    </NCheckboxGroup>
    <template #footer>
      <NSpace justify="end">
        <NButton :disabled="applying" @click="emit('skip')">跳过</NButton>
        <NButton type="primary" :loading="applying" @click="emit('confirm')">确定</NButton>
      </NSpace>
    </template>
  </NModal>
  <NModal
    :show="pendingExistingSelection != null"
    preset="card"
    title="确认重新开立措施"
    style="width: 420px"
    :mask-closable="false"
    :close-on-esc="false"
    :closable="false"
  >
    <p class="measure-replacement-notice">
      {{ pendingExistingSelection ? measureReplacementNotice(pendingExistingSelection.item) : '' }}
    </p>
    <template #footer>
      <NSpace justify="end">
        <NButton @click="cancelExistingSelection">取消</NButton>
        <NButton type="primary" @click="confirmExistingSelection">确认并勾选</NButton>
      </NSpace>
    </template>
  </NModal>
</template>

<style scoped>
.measure-prompt-tip {
  margin: 0 0 12px;
  font-size: 13px;
  line-height: 1.5;
  color: var(--color-text-secondary);
}

.measure-prompt-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.measure-prompt-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.measure-prompt-main {
  flex: 1 1 auto;
  min-width: 0;
}

.measure-prompt-stats {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 2px 4px;
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--color-text-secondary);
}

.measure-state-yes,
.measure-state-no {
  display: inline-block;
  min-width: 20px;
  padding: 0 4px;
  border-radius: 3px;
  font-weight: 700;
  text-align: center;
}

.measure-state-yes {
  color: var(--color-primary);
  background: var(--mix-color-primary-12-color-surface, rgba(var(--color-primary-rgb), 0.12));
}

.measure-state-no {
  color: var(--color-warning-text);
  background: var(--mix-color-warning-12-color-surface);
}

.measure-prompt-active {
  color: var(--color-primary);
  font-weight: 600;
}

.measure-replacement-notice {
  margin: 0;
  font-size: 14px;
  line-height: 1.7;
  color: var(--color-text-secondary);
}

.measure-prompt-controls {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 6px;
  flex: 0 0 210px;
}

.measure-freq-select {
  width: 140px;
}

.measure-count-block {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 4px;
}

.measure-count-field {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--color-text-secondary);
}

.measure-count-select {
  width: 132px;
}

.measure-count-block :deep(.n-input-number) {
  width: 132px;
}
</style>
