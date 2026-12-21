<script setup lang="ts">
import { ref, watch } from 'vue'
import { NButton, NEmpty, NSelect, NSpin, useMessage } from 'naive-ui'
import WardPicker from './WardPicker.vue'
import { useWardPatientPicker } from '../composables/useWardPatientPicker'
import NurseLoading from '../components/NurseLoading.vue'

withDefaults(
  defineProps<{
    title: string
    /** 医嘱页保留病区选择器；其它页通常用顶栏病区 */
    showWardPicker?: boolean
  }>(),
  { showWardPicker: false },
)

const message = useMessage()
const {
  wardCode,
  uiNotice,
  loadingPatients,
  patients,
  selectedCureNo,
  patientOptions,
  selectedPatient,
  loadPatients,
} = useWardPatientPicker()

watch(
  () => uiNotice.notice.value,
  (n) => {
    if (n) message[n.type](n.text)
  },
)

const reloadToken = ref(0)

async function reload() {
  await loadPatients()
  reloadToken.value += 1
}
</script>

<template>
  <div class="ward-embed">
    <div class="ward-embed-toolbar">
      <div class="ward-embed-title">{{ title }}</div>
      <div class="ward-embed-toolbar-right">
        <WardPicker v-if="showWardPicker" />
        <slot name="toolbar-extra" />
        <NSelect
          v-model:value="selectedCureNo"
          :options="patientOptions"
          :loading="loadingPatients"
          clearable
          filterable
          placeholder="选择病人"
          style="width: 220px"
          size="small"
          :disabled="!wardCode"
        />
        <NButton size="small" :loading="loadingPatients" :disabled="!wardCode" @click="reload">
          刷新
        </NButton>
      </div>
    </div>

    <div class="ward-embed-body">
      <div v-if="!wardCode" class="pane-empty">
        <NEmpty description="请先在顶栏选择科室或病区" />
      </div>
      <NSpin v-else :show="loadingPatients && !patients.length" class="ward-embed-spin" :rotate="false" :size="72">
          <template #icon><NurseLoading :size="72" text="" bare /></template>
          <template #description>加载中…</template>
        <slot
          :cure-no="selectedCureNo"
          :patient="selectedPatient"
          :reload-token="reloadToken"
        />
      </NSpin>
    </div>
  </div>
</template>

<style scoped>
.ward-embed {
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
  width: 100%;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  overflow: hidden;
  background: var(--color-surface);
}

.ward-embed-toolbar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 48px;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-surface);
  padding: 0 16px;
}

.ward-embed-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--color-text);
}

.ward-embed-toolbar-right {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-left: auto;
  flex-wrap: wrap;
}

.ward-embed-body {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.ward-embed-spin {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.ward-embed-spin :deep(.n-spin-container),
.ward-embed-spin :deep(.n-spin-content) {
  flex: 1;
  min-height: 0;
  height: 100% !important;
  display: flex;
  flex-direction: column;
}

.pane-empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 220px;
  padding: 48px 16px 64px;
  box-sizing: border-box;
}
</style>
