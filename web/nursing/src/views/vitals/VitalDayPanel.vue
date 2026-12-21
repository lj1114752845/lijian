<script setup lang="ts">
/**
 * 「日项目」录入面板：按平台配置的日项目目录渲染表单（数值/点选/文本 + 体重备注）。
 * 状态与保存由 VitalsView 通过上下文提供；本组件只负责渲染与把输入写回草稿。
 */
import { NAutoComplete, NButton, NIcon, NInput, NInputNumber } from 'naive-ui'
import { MicOutline } from '@vicons/ionicons5'
import { useVitalsContext } from './context'

const {
  cureNo,
  selectedDate,
  isDev,
  editLockMessage,
  dayEditable,
  selectedDaySummary,
  dayItems,
  dayForm,
  weightItem,
  weightNoteSuggestOptions,
  showIoPull,
  pullingIo,
  showAllergyPull,
  pullingAllergy,
  openIoPullModal,
  pullAllergySuggest,
  fillDemoDay,
  dayWidget,
  dayChartKey,
  dayNumberOf,
  daySuggestOptions,
  setDayValue,
  setDayValue1,
  setDayNumber,
  metricBound,
  openVitalVoice,
} = useVitalsContext()
</script>

<template>
  <div class="tab-toolbar">
    <span v-if="!dayEditable" class="tab-hint tab-hint-lock">{{ editLockMessage }}</span>
    <span v-else-if="selectedDaySummary" class="tab-hint">{{ selectedDaySummary }}</span>
    <NButton
      size="small"
      secondary
      :disabled="!dayEditable || !dayItems.length"
      @click="openVitalVoice('day')"
    >
      <template #icon>
        <NIcon :component="MicOutline" />
      </template>
      语音录入
    </NButton>
    <NButton
      v-if="showIoPull"
      class="io-pull-btn"
      size="tiny"
      :loading="pullingIo"
      :disabled="!dayEditable || pullingIo || !selectedDate"
      @click="openIoPullModal"
    >
      拉取出入量
    </NButton>
    <NButton
      v-if="showAllergyPull"
      class="io-pull-btn"
      size="tiny"
      :loading="pullingAllergy"
      :disabled="!dayEditable || pullingAllergy || !cureNo"
      @click="pullAllergySuggest"
    >
      拉取过敏史
    </NButton>
    <NButton
      v-if="isDev"
      size="tiny"
      secondary
      type="warning"
      :disabled="!dayEditable || !dayItems.length"
      @click="fillDemoDay"
    >
      填充
    </NButton>
  </div>
  <div v-if="!dayItems.length" class="tab-hint">未配置日项目（布局维护 · 体温单日项目）</div>
  <div v-else class="form">
    <template v-for="item in dayItems" :key="item.code">
      <div
        class="cell"
        :class="{ 'cell-full': String(item.span).toUpperCase() === 'FULL' }"
      >
        <span class="lab">{{ item.name }}</span>
        <div class="field">
          <NInputNumber
            v-if="dayWidget(item) === 'NUMBER'"
            :value="dayNumberOf(item.code)"
            :min="metricBound(item.code).min"
            :max="metricBound(item.code).max"
            :precision="dayChartKey(item) === 'weight' || dayChartKey(item) === 'height' ? 1 : undefined"
            :show-button="false"
            :disabled="!dayEditable"
            @update:value="(v) => setDayNumber(item.code, v)"
          >
            <template v-if="item.unit" #suffix>{{ item.unit }}</template>
          </NInputNumber>
          <NAutoComplete
            v-else-if="dayWidget(item) === 'SUGGEST'"
            :value="dayForm.values[item.code] ?? ''"
            :options="daySuggestOptions(item)"
            clearable
            placeholder="可输入或选择"
            :disabled="!dayEditable"
            @update:value="(v) => setDayValue(item.code, v ?? '')"
          />
          <NInput
            v-else
            :value="dayForm.values[item.code] ?? ''"
            :disabled="!dayEditable"
            @update:value="(v) => setDayValue(item.code, v ?? '')"
          />
        </div>
      </div>
    </template>
    <div v-if="weightItem" class="cell cell-full">
      <span class="lab">备注</span>
      <div class="field">
        <NAutoComplete
          :value="dayForm.value1[weightItem.code] ?? ''"
          :options="weightNoteSuggestOptions"
          clearable
          placeholder="体重备注等，可输入或选择"
          :disabled="!dayEditable"
          @update:value="(v) => setDayValue1(weightItem!.code, v ?? '')"
        />
      </div>
    </div>
  </div>
</template>

<style scoped>
.tab-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 8px;
  min-height: 28px;
}
.tab-hint {
  font-size: 12px;
  color: var(--color-text-muted);
}
.io-pull-btn {
  margin-left: auto;
  flex-shrink: 0;
}
.tab-hint-lock {
  color: var(--color-warning-text);
}
.form {
  display: grid;
  grid-template-columns: 1fr 1fr;
  column-gap: 16px;
  row-gap: 10px;
  padding: 12px 18px 14px;
  background: var(--color-surface);
}
.cell {
  display: grid;
  grid-template-columns: 56px minmax(0, 1fr);
  align-items: center;
  column-gap: 8px;
  min-width: 0;
  min-height: 32px;
}
.cell-full {
  grid-column: 1 / -1;
}
.lab {
  text-align: right;
  font-size: 13px;
  color: var(--color-text-secondary);
  line-height: 1.2;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.field {
  min-width: 0;
}
.field :deep(.n-input__suffix) {
  color: var(--color-text-muted);
  font-size: 12px;
}
.field :deep(.n-input),
.field :deep(.n-input-number),
.field :deep(.n-base-selection),
.field :deep(.n-auto-complete) {
  width: 100%;
}
</style>
