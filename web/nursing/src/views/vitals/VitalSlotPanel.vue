<script setup lang="ts">
/**
 * 「体征」录入面板：时点模式（常规/自由/24小时）+ 时点选择 + 各体征字段 + 附加体征项。
 * 状态与保存由 VitalsView 通过上下文提供；本组件只渲染并把输入写回草稿。
 */
import {
  NButton,
  NIcon,
  NInputGroup,
  NInputGroupLabel,
  NInputNumber,
  NSelect,
  NTimePicker,
} from 'naive-ui'
import { MicOutline } from '@vicons/ionicons5'
import { slotStatusOptions, tempRouteOptions } from './options'
import { useVitalsContext } from './context'

const {
  selectedDate,
  selectedHour,
  freeTimeTs,
  timeMode,
  timeModeOptions,
  hourOptions,
  onFreeTimePick,
  slotForm,
  extraForm,
  extraItems,
  chartEnabled,
  metricBound,
  numOrNull,
  slotEditable,
  editLockMessage,
  openHistory,
  isDev,
  fillDemoVitals,
  openVitalVoice,
} = useVitalsContext()
</script>

<template>
  <div class="tab-toolbar">
    <div class="slot-time-ctrls">
      <NSelect
        v-model:value="timeMode"
        :options="timeModeOptions"
        size="small"
        class="slot-mode"
      />
      <NTimePicker
        v-if="timeMode === 'free'"
        :value="freeTimeTs"
        format="HH:mm"
        size="small"
        class="slot-hour"
        :actions="null"
        @update:value="onFreeTimePick"
      />
      <NSelect
        v-else
        v-model:value="selectedHour"
        :options="hourOptions"
        size="small"
        class="slot-hour"
        placeholder="时点"
        :disabled="!hourOptions.length"
      />
    </div>
    <NButton
      size="small"
      secondary
      :disabled="!slotEditable"
      @click="openVitalVoice('slot')"
    >
      <template #icon>
        <NIcon :component="MicOutline" />
      </template>
      语音录入
    </NButton>
    <NButton
      size="small"
      secondary
      type="primary"
      class="hist-btn"
      @click="openHistory('SLOT')"
    >
      录入记录{{ selectedDate ? ` · ${selectedDate}` : '' }}
    </NButton>
    <NButton
      v-if="isDev"
      size="tiny"
      secondary
      type="warning"
      :disabled="!slotEditable"
      @click="fillDemoVitals"
    >
      填充
    </NButton>
    <span v-if="!slotEditable" class="tab-hint tab-hint-lock">{{ editLockMessage }}</span>
  </div>
  <div class="form">
    <div class="cell cell-full">
      <span class="lab">状态</span>
      <div class="field">
        <NSelect
          v-model:value="slotForm.slotStatus"
          :options="slotStatusOptions"
          :disabled="!slotEditable"
        />
      </div>
    </div>
    <template v-if="chartEnabled('temp')">
      <div class="cell">
        <span class="lab">体温</span>
        <div class="field">
          <NInputNumber
            v-model:value="slotForm.temperature"
            :min="metricBound('temp').min"
            :max="metricBound('temp').max"
            :precision="1"
            :show-button="false"
            :disabled="!slotEditable"
          >
            <template #suffix>℃</template>
          </NInputNumber>
        </div>
      </div>
      <div class="cell">
        <span class="lab">途径</span>
        <div class="field">
          <NSelect
            v-model:value="slotForm.tempRoute"
            :options="tempRouteOptions"
            clearable
            placeholder="请选择"
            :disabled="!slotEditable"
          />
        </div>
      </div>
      <div class="cell cell-full remeasure-row">
        <span class="lab">复测体温</span>
        <div class="field field-remeasure">
          <NInputNumber
            v-model:value="slotForm.temperature2"
            :min="metricBound('temp').min"
            :max="metricBound('temp').max"
            :precision="1"
            :show-button="false"
            :disabled="!slotEditable"
            placeholder="降温或复测后填写"
          >
            <template #suffix>℃</template>
          </NInputNumber>
          <span class="remeasure-hint">同档第二次体温（多用于物理/药物降温后）</span>
        </div>
      </div>
    </template>
    <div v-if="chartEnabled('pulse')" class="cell">
      <span class="lab">脉搏</span>
      <div class="field">
        <NInputNumber
          v-model:value="slotForm.pulse"
          :min="metricBound('pulse').min"
          :max="metricBound('pulse').max"
          :show-button="false"
          :disabled="!slotEditable"
        >
          <template #suffix>次/分</template>
        </NInputNumber>
      </div>
    </div>
    <div v-if="chartEnabled('hr')" class="cell">
      <span class="lab">心率</span>
      <div class="field">
        <NInputNumber
          v-model:value="slotForm.heartRate"
          :min="metricBound('hr').min"
          :max="metricBound('hr').max"
          :show-button="false"
          :disabled="!slotEditable"
        >
          <template #suffix>次/分</template>
        </NInputNumber>
      </div>
    </div>
    <div v-if="chartEnabled('resp')" class="cell">
      <span class="lab">呼吸</span>
      <div class="field">
        <NInputNumber
          v-model:value="slotForm.respiration"
          :min="metricBound('resp').min"
          :max="metricBound('resp').max"
          :show-button="false"
          :disabled="!slotEditable"
        >
          <template #suffix>次/分</template>
        </NInputNumber>
      </div>
    </div>
    <div v-if="chartEnabled('pain')" class="cell">
      <span class="lab">疼痛</span>
      <div class="field">
        <NInputNumber
          v-model:value="slotForm.painScore"
          :min="metricBound('pain').min"
          :max="metricBound('pain').max"
          :show-button="false"
          :disabled="!slotEditable"
        >
          <template #suffix>分</template>
        </NInputNumber>
      </div>
    </div>
    <div v-if="chartEnabled('bp')" class="cell cell-full bp-row">
      <span class="lab">血压</span>
      <div class="field field-bp">
        <NInputGroup>
          <NInputNumber
            v-model:value="slotForm.sbp"
            :min="metricBound('bp').min"
            :max="metricBound('bp').max"
            :show-button="false"
            :update-value-on-input="false"
            placeholder="收缩"
            :disabled="!slotEditable"
          />
          <NInputGroupLabel>/</NInputGroupLabel>
          <NInputNumber
            v-model:value="slotForm.dbp"
            :min="metricBound('bp').min"
            :max="metricBound('bp').max"
            :show-button="false"
            :update-value-on-input="false"
            placeholder="舒张"
            :disabled="!slotEditable"
          />
          <NInputGroupLabel>mmHg</NInputGroupLabel>
        </NInputGroup>
      </div>
    </div>
    <template v-for="item in extraItems" :key="`extra-${item.code}`">
      <div class="cell">
        <span class="lab">{{ item.name }}</span>
        <div class="field">
          <NInputNumber
            :value="numOrNull(extraForm[item.code])"
            :min="metricBound(item.code).min"
            :max="metricBound(item.code).max"
            :show-button="false"
            :disabled="!slotEditable"
            @update:value="(v) => (extraForm[item.code] = v == null ? '' : String(v))"
          >
            <template v-if="item.unit" #suffix>{{ item.unit }}</template>
          </NInputNumber>
        </div>
      </div>
    </template>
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
.tab-hint-lock {
  color: var(--color-warning-text);
}
.hist-btn {
  margin-left: auto;
  flex-shrink: 0;
}
.slot-time-ctrls {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.slot-mode {
  width: 96px;
  flex-shrink: 0;
}
.slot-hour {
  width: 96px;
  flex-shrink: 0;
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
.bp-row {
  margin-top: 4px;
  padding-top: 8px;
  border-top: 1px dashed var(--color-border);
}
.cell-full .field-bp {
  max-width: 280px;
  min-width: 0;
}
.field-remeasure {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-width: 280px;
}
.remeasure-hint {
  font-size: 12px;
  color: var(--color-text-muted);
  line-height: 1.3;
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
.field-bp {
  min-width: 0;
}
.field-bp :deep(.n-input-group) {
  width: 100%;
  display: inline-flex;
}
.field-bp :deep(.n-input-number) {
  flex: 1 1 0;
  min-width: 0;
  width: auto;
}
.field-bp :deep(.n-input-group-label) {
  padding: 0 8px;
  color: var(--color-text-muted);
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
